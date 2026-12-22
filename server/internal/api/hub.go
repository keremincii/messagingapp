package api

import (
	"context"
	"sync"
	"time"

	"github.com/coder/websocket"
	"github.com/coder/websocket/wsjson"
)

// hub, çevrimiçi kullanıcıların WebSocket bağlantılarını tutar.
type hub struct {
	mu    sync.Mutex
	conns map[int64]map[*websocket.Conn]struct{}
}

func newHub() *hub {
	return &hub{conns: make(map[int64]map[*websocket.Conn]struct{})}
}

// add bağlantıyı kaydeder; ilk bağlantıysa true döner.
func (h *hub) add(userID int64, c *websocket.Conn) (cameOnline bool) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if h.conns[userID] == nil {
		h.conns[userID] = make(map[*websocket.Conn]struct{})
		cameOnline = true
	}
	h.conns[userID][c] = struct{}{}
	return cameOnline
}

// remove bağlantıyı siler; son bağlantıysa true döner.
func (h *hub) remove(userID int64, c *websocket.Conn) (wentOffline bool) {
	h.mu.Lock()
	defer h.mu.Unlock()
	delete(h.conns[userID], c)
	if len(h.conns[userID]) == 0 {
		delete(h.conns, userID)
		return true
	}
	return false
}

func (h *hub) isOnline(userID int64) bool {
	h.mu.Lock()
	defer h.mu.Unlock()
	return len(h.conns[userID]) > 0
}

// send, olayı kullanıcının açık bağlantılarına yollar.
func (h *hub) send(userID int64, v any) {
	h.mu.Lock()
	targets := make([]*websocket.Conn, 0, len(h.conns[userID]))
	for c := range h.conns[userID] {
		targets = append(targets, c)
	}
	h.mu.Unlock()
	write(targets, v)
}

// broadcast, olayı except dışındaki bütün çevrimiçi kullanıcılara yollar.
func (h *hub) broadcast(except int64, v any) {
	h.mu.Lock()
	var targets []*websocket.Conn
	for id, cs := range h.conns {
		if id == except {
			continue
		}
		for c := range cs {
			targets = append(targets, c)
		}
	}
	h.mu.Unlock()
	write(targets, v)
}

// write kilit dışında çalışır: yavaş bir telefon bütün sunucuyu bekletmesin.
func write(targets []*websocket.Conn, v any) {
	for _, c := range targets {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		// hata önemsiz: kopan bağlantıyı okuma döngüsü temizler
		_ = wsjson.Write(ctx, c, v)
		cancel()
	}
}

// closeAll, bütün bağlantılara "sunucu kapanıyor" (1001) der.
func (h *hub) closeAll() {
	h.mu.Lock()
	var all []*websocket.Conn
	for _, cs := range h.conns {
		for c := range cs {
			all = append(all, c)
		}
	}
	h.mu.Unlock()
	for _, c := range all {
		c.Close(websocket.StatusGoingAway, "server shutting down")
	}
}

// event, sunucudan telefona giden olay.
type event struct {
	Type string `json:"type"` // "message" | "update" | "read" | "presence" | "typing" | "story"

	Message *message `json:"message,omitempty"` // message: yeni, update: silinen mesaj

	UserID   int64      `json:"user_id,omitempty"`   // read: okuyan, presence: durumu değişen, typing: yazan, story: paylaşan
	UpTo     int64      `json:"up_to,omitempty"`     // read: bu id'ye kadar okundu
	Online   *bool      `json:"online,omitempty"`    // presence
	LastSeen *time.Time `json:"last_seen,omitempty"` // presence (çevrimdışı olunca)
}

// clientEvent, telefondan sunucuya gelen olay.
type clientEvent struct {
	Type string `json:"type"`  // "read" | "typing"
	With int64  `json:"with"`  // read: kimin mesajlarını okudum, typing: kime yazıyorum
	UpTo int64  `json:"up_to"` // read: hangi id'ye kadar
}
