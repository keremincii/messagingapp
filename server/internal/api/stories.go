package api

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"strconv"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
)

type storyKey struct {
	UserID int64  `json:"user_id"`
	Body   []byte `json:"body"` // fotoğrafın anahtarı, bu kişi için şifreli
}

type storyRequest struct {
	AttachmentID int64      `json:"attachment_id"`
	Keys         []storyKey `json:"keys"`
}

type story struct {
	ID          int64     `json:"id"`
	UserID      int64     `json:"user_id"`
	DisplayName string    `json:"display_name"`
	AvatarID    *int64    `json:"avatar_id"`
	Body        []byte    `json:"body"` // isteyen kişinin açabileceği kopya
	CreatedAt   time.Time `json:"created_at"`
}

// POST /stories: hikayeyi, görebilecek kişilerin anahtarlarıyla kaydeder.
func (s *Server) createStory(w http.ResponseWriter, r *http.Request) {
	me := userID(r)

	var req storyRequest
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20)).Decode(&req); err != nil {
		http.Error(w, "invalid json", http.StatusBadRequest)
		return
	}
	ids, bodies := make([]int64, 0, len(req.Keys)), make([][]byte, 0, len(req.Keys))
	for _, k := range req.Keys {
		if len(k.Body) == 0 {
			http.Error(w, "empty key", http.StatusBadRequest)
			return
		}
		ids, bodies = append(ids, k.UserID), append(bodies, k.Body)
	}

	// Tek sorgu: hikaye ve anahtarları ya birlikte kaydolur ya hiç
	tag, err := s.db.Exec(r.Context(), `
		WITH s AS (
			INSERT INTO stories (user_id, attachment_id)
			SELECT $1, id FROM attachments WHERE id = $2 AND owner_id = $1
			RETURNING id
		)
		INSERT INTO story_keys (story_id, user_id, body)
		SELECT s.id, k.user_id, k.body
		  FROM s, unnest($3::bigint[], $4::bytea[]) AS k(user_id, body)`,
		me, req.AttachmentID, ids, bodies,
	)
	var pgErr *pgconn.PgError
	if errors.As(err, &pgErr) && (pgErr.Code == "23503" || pgErr.Code == "23505") { // olmayan ya da tekrar eden kişi
		http.Error(w, "invalid keys", http.StatusBadRequest)
		return
	}
	if err != nil {
		slog.Error("create story", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	if tag.RowsAffected() == 0 {
		http.Error(w, "invalid attachment_id or keys", http.StatusBadRequest)
		return
	}
	w.WriteHeader(http.StatusCreated)

	// Çevrimiçi olanlara haber ver, listelerini yenilesinler
	go func() {
		for _, id := range ids {
			s.hub.send(id, event{Type: "story", UserID: me})
		}
	}()
}

// GET /stories: bana açık, son 24 saatteki hikayeler.
func (s *Server) listStories(w http.ResponseWriter, r *http.Request) {
	s.deleteOldStories(r.Context())

	rows, _ := s.db.Query(r.Context(), `
		SELECT s.id, u.id, u.display_name, u.avatar_id, k.body, s.created_at
		  FROM story_keys k
		  JOIN stories s ON s.id = k.story_id
		  JOIN users u ON u.id = s.user_id
		 WHERE k.user_id = $1 AND s.created_at > now() - interval '24 hours'
		 ORDER BY s.id`,
		userID(r),
	)
	stories, err := pgx.CollectRows(rows, pgx.RowToStructByPos[story])
	if err != nil {
		slog.Error("list stories", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	writeJSON(w, http.StatusOK, stories)
}

// DELETE /stories/{id}: kendi hikayemi siler.
func (s *Server) deleteStory(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil {
		http.Error(w, "invalid id", http.StatusBadRequest)
		return
	}
	// Fotoğraf silinince hikaye ve anahtarları da silinir (ON DELETE CASCADE)
	tag, err := s.db.Exec(r.Context(),
		`DELETE FROM attachments WHERE id = (SELECT attachment_id FROM stories WHERE id = $1 AND user_id = $2)`,
		id, userID(r),
	)
	if err != nil {
		slog.Error("delete story", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	if tag.RowsAffected() == 0 {
		http.NotFound(w, r)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// deleteOldStories, 24 saati geçen hikayeleri fotoğraflarıyla siler.
func (s *Server) deleteOldStories(ctx context.Context) {
	_, err := s.db.Exec(ctx,
		`DELETE FROM attachments WHERE id IN
		 (SELECT attachment_id FROM stories WHERE created_at <= now() - interval '24 hours')`)
	if err != nil {
		slog.Error("delete old stories", "err", err)
	}
}
