package api

import (
	"log/slog"
	"net/http"

	"github.com/jackc/pgx/v5"
)

type chat struct {
	User        user    `json:"user"`
	LastMessage message `json:"last_message"`
	Unread      int     `json:"unread"`
}

// GET /chats: sohbet listesi, son mesajla birlikte.
func (s *Server) listChats(w http.ResponseWriter, r *http.Request) {
	me := userID(r)

	rows, _ := s.db.Query(r.Context(), `
		WITH last AS (
			-- Her karşı taraf için sadece en son mesaj (DISTINCT ON).
			SELECT DISTINCT ON (other)
			       CASE WHEN sender_id = $1 THEN receiver_id ELSE sender_id END AS other,
			       id, sender_id, receiver_id,
			       CASE WHEN sender_id = $1 THEN body_for_sender ELSE body_for_receiver END AS body,
			       created_at, read_at, deleted
			  FROM messages
			 WHERE sender_id = $1 OR receiver_id = $1
			 ORDER BY other, id DESC
		)
		SELECT u.id, u.display_name, u.public_key, u.status, u.avatar_id, u.last_seen,
		       l.id, l.sender_id, l.receiver_id, l.body, l.created_at, l.read_at, l.deleted,
		       (SELECT count(*) FROM messages
		         WHERE sender_id = l.other AND receiver_id = $1 AND read_at IS NULL)
		  FROM last l
		  JOIN users u ON u.id = l.other
		 ORDER BY l.id DESC`,
		me,
	)
	chats, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (chat, error) {
		var c chat
		u, m := &c.User, &c.LastMessage
		err := row.Scan(
			&u.ID, &u.DisplayName, &u.PublicKey, &u.Status, &u.AvatarID, &u.LastSeen,
			&m.ID, &m.SenderID, &m.ReceiverID, &m.Body, &m.CreatedAt, &m.ReadAt, &m.Deleted,
			&c.Unread,
		)
		u.Online = s.hub.isOnline(u.ID)
		return c, err
	})
	if err != nil {
		slog.Error("list chats", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	writeJSON(w, http.StatusOK, chats)
}
