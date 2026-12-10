package api

import (
	"errors"
	"log"
	"net/http"
	"strconv"
	"time"

	"github.com/jackc/pgx/v5"
)

type user struct {
	ID          int64      `json:"id"`
	DisplayName string     `json:"display_name"`
	PublicKey   []byte     `json:"public_key"`
	Online      bool       `json:"online"`
	LastSeen    *time.Time `json:"last_seen"` // hiç bağlanmadıysa null
}

func (s *Server) getUser(w http.ResponseWriter, r *http.Request, id int64) {
	var u user
	err := s.db.QueryRow(r.Context(),
		`SELECT id, display_name, public_key, last_seen FROM users WHERE id = $1`, id,
	).Scan(&u.ID, &u.DisplayName, &u.PublicKey, &u.LastSeen)
	u.Online = s.hub.isOnline(id)
	if errors.Is(err, pgx.ErrNoRows) {
		http.Error(w, "user not found", http.StatusNotFound)
		return
	}
	if err != nil {
		log.Println("get user:", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	writeJSON(w, http.StatusOK, u)
}

// GET /me: token sahibinin kendi bilgileri.
func (s *Server) me(w http.ResponseWriter, r *http.Request) {
	s.getUser(w, r, userID(r))
}

// GET /users/{id}: başka bir kullanıcının adı ve public key'i (mesajı şifrelemek için).
func (s *Server) userByID(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil {
		http.Error(w, "invalid id", http.StatusBadRequest)
		return
	}
	s.getUser(w, r, id)
}
