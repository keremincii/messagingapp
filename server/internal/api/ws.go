package api

import (
	"context"
	"log/slog"
	"net/http"
	"time"

	"github.com/coder/websocket"
	"github.com/coder/websocket/wsjson"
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

	if s.hub.add(me, c) {
		s.hub.broadcast(me, event{Type: "presence", UserID: me, Online: new(true)})
	}
	defer s.disconnected(me, c)

	ctx, cancel := context.WithCancel(r.Context())
	defer cancel()

	// Okuma döngüsü ayrı goroutine'de: telefondan gelen olayları işler.
	// Bağlantı koparsa Read hata verir, cancel() ile ping döngüsü de biter.
	go func() {
		defer cancel()
		for {
			var in clientEvent
			if err := wsjson.Read(ctx, c, &in); err != nil {
				return
			}
			s.handleClientEvent(ctx, me, in)
		}
	}()

	// ══ SUNUM 31: Ping ══
	//    İnternet aniden kesilirse TCP fark etmez; 30 sn'de bir ping, cevap yoksa bağlantı kapatılır.
	t := time.NewTicker(pingInterval)
	defer t.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			// Ölü bağlantıları (ör. telefonun interneti kesildi) yakalamak için ping.
			pctx, pcancel := context.WithTimeout(ctx, 10*time.Second)
			err := c.Ping(pctx)
			pcancel()
			if err != nil {
				return
			}
		}
	}
}

// disconnected, bağlantı kapanınca çalışır. Kullanıcının son bağlantısıysa
// son görülme zamanını kaydeder ve herkese "çevrimdışı oldu" der.
func (s *Server) disconnected(me int64, c *websocket.Conn) {
	if !s.hub.remove(me, c) {
		return
	}
	// İsteğin context'i iptal olmuş olabilir, bu yüzden yeni bir context.
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	var lastSeen time.Time
	err := s.db.QueryRow(ctx,
		`UPDATE users SET last_seen = now() WHERE id = $1 RETURNING last_seen`, me,
	).Scan(&lastSeen)
	if err != nil {
		slog.Error("last_seen", "err", err)
		return
	}
	s.hub.broadcast(me, event{Type: "presence", UserID: me, Online: new(false), LastSeen: &lastSeen})
}

func (s *Server) handleClientEvent(ctx context.Context, me int64, in clientEvent) {
	switch in.Type {
	case "read":
		s.markRead(ctx, me, in.With, in.UpTo)
	}
}

// markRead: "with" kullanıcısının bana gönderdiği, upTo'ya kadarki
// mesajları okundu yapar ve gönderene haber verir (mavi tik).
func (s *Server) markRead(ctx context.Context, me, with, upTo int64) {
	tag, err := s.db.Exec(ctx,
		`UPDATE messages SET read_at = now()
		  WHERE sender_id = $1 AND receiver_id = $2 AND id <= $3 AND read_at IS NULL`,
		with, me, upTo,
	)
	if err != nil {
		slog.Error("mark read", "err", err)
		return
	}
	if tag.RowsAffected() > 0 {
		s.hub.send(with, event{Type: "read", UserID: me, UpTo: upTo})
	}
}
