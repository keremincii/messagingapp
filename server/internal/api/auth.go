package api

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/json"
	"log"
	"net/http"
	"strings"
)

type registerRequest struct {
	DisplayName string `json:"display_name"`
	PublicKey   []byte `json:"public_key"` // JSON'da base64, Go otomatik çözer
}

type registerResponse struct {
	ID    int64  `json:"id"`
	Token string `json:"token"`
}

func (s *Server) register(w http.ResponseWriter, r *http.Request) {
	var req registerRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "invalid json", http.StatusBadRequest)
		return
	}

	req.DisplayName = strings.TrimSpace(req.DisplayName)
	if req.DisplayName == "" || len(req.DisplayName) > 50 || len(req.PublicKey) == 0 {
		http.Error(w, "display_name and public_key required", http.StatusBadRequest)
		return
	}

	token := rand.Text()
	hash := sha256.Sum256([]byte(token))

	var id int64
	err := s.db.QueryRow(r.Context(),
		`INSERT INTO users (display_name, public_key, token_hash)
		 VALUES ($1, $2, $3) RETURNING id`,
		req.DisplayName, req.PublicKey, hash[:],
	).Scan(&id)
	if err != nil {
		log.Println("register:", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}

	writeJSON(w, http.StatusCreated, registerResponse{ID: id, Token: token})
}
