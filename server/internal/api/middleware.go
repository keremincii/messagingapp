package api

import (
	"context"
	"crypto/sha256"
	"errors"
	"log/slog"
	"net/http"
	"strings"

	"github.com/jackc/pgx/v5"
)

type ctxKey struct{}

// ══ SUNUM 17: Middleware ══
//    Korumalı her istekte önce token kontrol edilir, kullanıcının kim olduğu buradan belirlenir.

// requireAuth, isteği "Authorization: Bearer <token>" header'ına göre doğrular
// ve kullanıcının id'sini context'e koyup asıl handler'ı çağırır.
func (s *Server) requireAuth(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		token, ok := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
		if !ok || token == "" {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}

		hash := sha256.Sum256([]byte(token))

		var id int64
		err := s.db.QueryRow(r.Context(),
			`SELECT id FROM users WHERE token_hash = $1`, hash[:],
		).Scan(&id)
		if errors.Is(err, pgx.ErrNoRows) {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
		if err != nil {
			slog.Error("auth", "err", err)
			http.Error(w, "internal error", http.StatusInternalServerError)
			return
		}

		ctx := context.WithValue(r.Context(), ctxKey{}, id)
		next(w, r.WithContext(ctx))
	}
}

// userID, requireAuth'un context'e koyduğu id'yi geri okur.
func userID(r *http.Request) int64 {
	return r.Context().Value(ctxKey{}).(int64)
}
