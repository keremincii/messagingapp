package api

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/json"
	"log/slog"
	"net/http"
	"strings"
	"unicode/utf8"
)

type registerRequest struct {
	DisplayName string `json:"display_name"`
	PublicKey   []byte `json:"public_key"` // JSON'da base64, Go otomatik çözer
}

type registerResponse struct {
	ID    int64  `json:"id"`
	Token string `json:"token"`
}

// POST /register: isim ve açık anahtarla kayıt. Şifre yoktur; kimlik,
// burada üretilen token'dır ve veritabanında sadece SHA-256 özeti tutulur.
// Token yüksek entropili rastgele bir değer olduğu için bcrypt gibi yavaş
// bir özet fonksiyonuna gerek yoktur; bcrypt, tahmin edilebilir insan
// şifreleri içindir.
func (s *Server) register(w http.ResponseWriter, r *http.Request) {
	var req registerRequest
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 8<<10)).Decode(&req); err != nil {
		http.Error(w, "invalid json", http.StatusBadRequest)
		return
	}

	req.DisplayName = strings.TrimSpace(req.DisplayName)
	if req.DisplayName == "" || utf8.RuneCountInString(req.DisplayName) > 50 || len(req.PublicKey) == 0 {
		http.Error(w, "display_name and public_key required", http.StatusBadRequest)
		return
	}

	// ══ SUNUM 28: Token: veritabanında sadece özeti ══
	//    Veritabanı çalınsa bile token'lar kullanılamaz. bcrypt gerekmez: token rastgele, tahmin edilemez.
	token := rand.Text()
	hash := sha256.Sum256([]byte(token))

	var id int64
	err := s.db.QueryRow(r.Context(),
		`INSERT INTO users (display_name, public_key, token_hash)
		 VALUES ($1, $2, $3) RETURNING id`,
		req.DisplayName, req.PublicKey, hash[:],
	).Scan(&id)
	if err != nil {
		slog.Error("register", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}

	writeJSON(w, http.StatusCreated, registerResponse{ID: id, Token: token})
}
