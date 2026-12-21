package api

import (
	"encoding/json"
	"log/slog"
	"net/http"
	"strings"
	"unicode/utf8"
)

const maxStatus = 100 // karakter

type profileRequest struct {
	Status   string `json:"status"`
	AvatarID *int64 `json:"avatar_id"` // null: fotoğraf yok
}

// PUT /me: durum yazısını ve profil fotoğrafını değiştirir.
func (s *Server) updateMe(w http.ResponseWriter, r *http.Request) {
	var req profileRequest
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 8<<10)).Decode(&req); err != nil {
		http.Error(w, "invalid json", http.StatusBadRequest)
		return
	}
	req.Status = strings.TrimSpace(req.Status)
	if utf8.RuneCountInString(req.Status) > maxStatus {
		http.Error(w, "status too long", http.StatusBadRequest)
		return
	}

	// Sadece kendi yüklediği dosya profil fotoğrafı olabilir
	tag, err := s.db.Exec(r.Context(),
		`UPDATE users SET status = $2, avatar_id = $3
		  WHERE id = $1
		    AND ($3::bigint IS NULL OR EXISTS
		        (SELECT 1 FROM attachments WHERE id = $3 AND owner_id = $1))`,
		userID(r), req.Status, req.AvatarID,
	)
	if err != nil {
		slog.Error("update profile", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	if tag.RowsAffected() == 0 {
		http.Error(w, "invalid avatar_id", http.StatusBadRequest)
		return
	}
	s.getUser(w, r, userID(r))
}
