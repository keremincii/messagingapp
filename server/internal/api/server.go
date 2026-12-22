// Package api, MessagingApp sunucusunun HTTP uçları ve WebSocket hub'ı.
package api

import (
	"encoding/json"
	"net/http"

	"github.com/jackc/pgx/v5/pgxpool"
)

// Server, HTTP uçlarının ortak bağımlılıklarını tutar.
type Server struct {
	db  *pgxpool.Pool
	hub *hub
}

// New, veritabanı havuzunu kullanan yeni bir sunucu oluşturur.
func New(db *pgxpool.Pool) *Server {
	return &Server{db: db, hub: newHub()}
}

// CloseConnections bütün WebSocket bağlantılarını kapatır (sunucu kapanırken).
func (s *Server) CloseConnections() { s.hub.closeAll() }

// Routes, bütün uçları bağlanmış http.Handler'ı döndürür.
func (s *Server) Routes() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health", s.health)
	mux.HandleFunc("POST /register", s.register)
	mux.HandleFunc("GET /me", s.requireAuth(s.me))
	mux.HandleFunc("PUT /me", s.requireAuth(s.updateMe))
	mux.HandleFunc("GET /users/{id}", s.requireAuth(s.userByID))
	mux.HandleFunc("GET /users", s.requireAuth(s.searchUsers))
	mux.HandleFunc("GET /chats", s.requireAuth(s.listChats))
	mux.HandleFunc("POST /messages", s.requireAuth(s.sendMessage))
	mux.HandleFunc("GET /messages", s.requireAuth(s.listMessages))
	mux.HandleFunc("DELETE /messages/{id}", s.requireAuth(s.deleteMessage))
	mux.HandleFunc("POST /stories", s.requireAuth(s.createStory))
	mux.HandleFunc("GET /stories", s.requireAuth(s.listStories))
	mux.HandleFunc("DELETE /stories/{id}", s.requireAuth(s.deleteStory))
	mux.HandleFunc("POST /attachments", s.requireAuth(s.uploadAttachment))
	mux.HandleFunc("GET /attachments/{id}", s.requireAuth(s.downloadAttachment))
	mux.HandleFunc("GET /ws", s.requireAuth(s.serveWS))
	return mux
}

func (s *Server) health(w http.ResponseWriter, r *http.Request) {
	if err := s.db.Ping(r.Context()); err != nil {
		http.Error(w, "db down", http.StatusServiceUnavailable)
		return
	}
	w.Write([]byte("ok"))
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(v)
}
