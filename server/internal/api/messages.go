package api

import (
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"strconv"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
)

type sendRequest struct {
	ReceiverID      int64  `json:"receiver_id"`
	BodyForReceiver []byte `json:"body_for_receiver"`
	BodyForSender   []byte `json:"body_for_sender"`
}

type message struct {
	ID         int64      `json:"id"`
	SenderID   int64      `json:"sender_id"`
	ReceiverID int64      `json:"receiver_id"`
	Body       []byte     `json:"body"` // isteyen kişinin açabileceği kopya
	CreatedAt  time.Time  `json:"created_at"`
	ReadAt     *time.Time `json:"read_at"` // okunmadıysa null
}

const maxBody = 64 << 10 // 64 KB

// ══ SUNUM 18: Mesaj kaydet + anında ilet ══
//    Önce veritabanına (şifreli) yazılır. Alıcı bağlıysa hub üzerinden WebSocket ile hemen gider.
//    hub: çevrimiçi kullanıcıların bağlantıları; birçok goroutine eriştiği için mutex ile korunur.

// POST /messages: şifreli mesajı kaydeder.
func (s *Server) sendMessage(w http.ResponseWriter, r *http.Request) {
	me := userID(r)

	var req sendRequest
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 2*maxBody)).Decode(&req); err != nil {
		http.Error(w, "invalid json", http.StatusBadRequest)
		return
	}
	if req.ReceiverID == me || len(req.BodyForReceiver) == 0 || len(req.BodyForSender) == 0 {
		http.Error(w, "receiver_id, body_for_receiver and body_for_sender required", http.StatusBadRequest)
		return
	}

	m := message{SenderID: me, ReceiverID: req.ReceiverID, Body: req.BodyForSender}
	err := s.db.QueryRow(r.Context(),
		`INSERT INTO messages (sender_id, receiver_id, body_for_receiver, body_for_sender)
		 VALUES ($1, $2, $3, $4) RETURNING id, created_at`,
		me, req.ReceiverID, req.BodyForReceiver, req.BodyForSender,
	).Scan(&m.ID, &m.CreatedAt)

	var pgErr *pgconn.PgError
	if errors.As(err, &pgErr) && pgErr.Code == "23503" { // foreign key ihlali
		http.Error(w, "receiver not found", http.StatusNotFound)
		return
	}
	if err != nil {
		slog.Error("send message", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}

	writeJSON(w, http.StatusCreated, m)

	// Alıcı çevrimiçiyse anında ilet (alıcının kopyasıyla).
	forReceiver := m
	forReceiver.Body = req.BodyForReceiver
	go s.hub.send(req.ReceiverID, event{Type: "message", Message: &forReceiver})
}

// GET /messages?with={id}&after={id}: iki kişi arasındaki sohbet, eskiden yeniye.
// after verilirse sadece o id'den sonraki mesajlar gelir.
func (s *Server) listMessages(w http.ResponseWriter, r *http.Request) {
	me := userID(r)

	other, err := strconv.ParseInt(r.URL.Query().Get("with"), 10, 64)
	if err != nil {
		http.Error(w, "invalid with", http.StatusBadRequest)
		return
	}
	var after int64
	if v := r.URL.Query().Get("after"); v != "" {
		if after, err = strconv.ParseInt(v, 10, 64); err != nil {
			http.Error(w, "invalid after", http.StatusBadRequest)
			return
		}
	}

	rows, _ := s.db.Query(r.Context(),
		`SELECT id, sender_id, receiver_id,
		        CASE WHEN sender_id = $1 THEN body_for_sender ELSE body_for_receiver END,
		        created_at, read_at
		   FROM messages
		  WHERE ((sender_id = $1 AND receiver_id = $2) OR (sender_id = $2 AND receiver_id = $1))
		    AND id > $3
		  ORDER BY id
		  LIMIT 100`,
		me, other, after,
	)
	msgs, err := pgx.CollectRows(rows, pgx.RowToStructByPos[message])
	if err != nil {
		slog.Error("list messages", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}

	writeJSON(w, http.StatusOK, msgs)
}
