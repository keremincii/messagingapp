package api

import (
	"context"
	"net/http"
	"time"

	"github.com/coder/websocket"
)

const pingInterval = 30 * time.Second

// GET /ws: telefonun açık tuttuğu anlık bağlantı.
// requireAuth'tan geçtiği için kimin bağlandığını biliyoruz.
func (s *Server) serveWS(w http.ResponseWriter, r *http.Request) {
	me := userID(r)

	c, err := websocket.Accept(w, r, nil)
	if err != nil {
		return // Accept hatayı istemciye kendisi yazar
	}
	defer c.CloseNow()

	s.hub.add(me, c)
	defer s.hub.remove(me, c)

	// Şimdilik istemciden mesaj beklemiyoruz. CloseRead gelen kontrol
	// çerçevelerini işler ve bağlantı kapanınca ctx'i iptal eder.
	ctx := c.CloseRead(r.Context())

	t := time.NewTicker(pingInterval)
	defer t.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			// Ölü bağlantıları (ör. telefonun interneti kesildi) yakalamak için ping.
			pctx, cancel := context.WithTimeout(ctx, 10*time.Second)
			err := c.Ping(pctx)
			cancel()
			if err != nil {
				return
			}
		}
	}
}
