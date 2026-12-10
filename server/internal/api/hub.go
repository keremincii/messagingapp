package api

import (
	"context"
	"sync"
	"time"

	"github.com/coder/websocket"
	"github.com/coder/websocket/wsjson"
)

// hub, şu an çevrimiçi olan kullanıcıların WebSocket bağlantılarını tutar.
// Bir kullanıcının birden fazla bağlantısı olabilir (ör. iki emülatör).
type hub struct {
	mu    sync.Mutex
	conns map[int64]map[*websocket.Conn]struct{}
}

func newHub() *hub {
	return &hub{conns: make(map[int64]map[*websocket.Conn]struct{})}
}

func (h *hub) add(userID int64, c *websocket.Conn) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if h.conns[userID] == nil {
		h.conns[userID] = make(map[*websocket.Conn]struct{})
	}
	h.conns[userID][c] = struct{}{}
}

func (h *hub) remove(userID int64, c *websocket.Conn) {
	h.mu.Lock()
	defer h.mu.Unlock()
	delete(h.conns[userID], c)
	if len(h.conns[userID]) == 0 {
		delete(h.conns, userID)
	}
}

// send, olayı kullanıcının açık olan bütün bağlantılarına yollar.
// Kullanıcı çevrimdışıysa hiçbir şey yapmaz; mesaj zaten veritabanında,
// telefon bağlanınca GET /messages ile çeker.
func (h *hub) send(userID int64, v any) {
	h.mu.Lock()
	targets := make([]*websocket.Conn, 0, len(h.conns[userID]))
	for c := range h.conns[userID] {
		targets = append(targets, c)
	}
	h.mu.Unlock()

	for _, c := range targets {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		wsjson.Write(ctx, c, v)
		cancel()
	}
}

// event, WebSocket üzerinden giden her şeyin zarfı.
type event struct {
	Type    string   `json:"type"`
	Message *message `json:"message,omitempty"`
}
