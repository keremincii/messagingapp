package api

import (
	"errors"
	"log/slog"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
)

type user struct {
	ID          int64      `json:"id"`
	DisplayName string     `json:"display_name"`
	PublicKey   []byte     `json:"public_key"`
	Status      string     `json:"status"`
	AvatarID    *int64     `json:"avatar_id"` // profil fotoğrafı yoksa null
	Online      bool       `json:"online"`
	LastSeen    *time.Time `json:"last_seen"` // hiç bağlanmadıysa null
}

func (s *Server) getUser(w http.ResponseWriter, r *http.Request, id int64) {
	var u user
	err := s.db.QueryRow(r.Context(),
		`SELECT id, display_name, public_key, status, avatar_id, last_seen FROM users WHERE id = $1`, id,
	).Scan(&u.ID, &u.DisplayName, &u.PublicKey, &u.Status, &u.AvatarID, &u.LastSeen)
	if errors.Is(err, pgx.ErrNoRows) {
		http.Error(w, "user not found", http.StatusNotFound)
		return
	}
	if err != nil {
		slog.Error("get user", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	u.Online = s.hub.isOnline(id)
	writeJSON(w, http.StatusOK, u)
}

// GET /me: token sahibinin kendi bilgileri.
func (s *Server) me(w http.ResponseWriter, r *http.Request) {
	s.getUser(w, r, userID(r))
}

// GET /users/{id}: kullanıcının adı ve açık anahtarı.
func (s *Server) userByID(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil {
		http.Error(w, "invalid id", http.StatusBadRequest)
		return
	}
	s.getUser(w, r, id)
}

// GET /users?q=ali: isimle kullanıcı arama (yeni sohbet başlatmak için).
func (s *Server) searchUsers(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		http.Error(w, "q required", http.StatusBadRequest)
		return
	}

	// hata CollectRows'ta döner (pgx kullanımı)
	rows, _ := s.db.Query(r.Context(),
		`SELECT id, display_name, public_key, status, avatar_id, last_seen
		   FROM users
		  WHERE display_name ILIKE '%' || $1 || '%' AND id <> $2
		  ORDER BY display_name
		  LIMIT 20`,
		escapeLike(q), userID(r),
	)
	users, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (user, error) {
		var u user
		err := row.Scan(&u.ID, &u.DisplayName, &u.PublicKey, &u.Status, &u.AvatarID, &u.LastSeen)
		u.Online = s.hub.isOnline(u.ID)
		return u, err
	})
	if err != nil {
		slog.Error("search users", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	writeJSON(w, http.StatusOK, users)
}

// escapeLike, aramada % ve _ karakterlerini düz karakter yapar.
func escapeLike(s string) string {
	return strings.NewReplacer(`\`, `\\`, `%`, `\%`, `_`, `\_`).Replace(s)
}
