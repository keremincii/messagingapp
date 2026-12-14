package api

import (
	"errors"
	"io"
	"log/slog"
	"net/http"
	"strconv"

	"github.com/jackc/pgx/v5"
)

const maxAttachment = 5 << 20 // 5 MB (telefon fotoğrafı küçültüp gönderir)

// POST /attachments: gövde, şifrelenmiş dosyanın ham baytlarıdır.
// Sunucu bunun bir fotoğraf olduğunu bile bilmez; sadece saklar.
func (s *Server) uploadAttachment(w http.ResponseWriter, r *http.Request) {
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, maxAttachment))
	if err != nil {
		http.Error(w, "file too large", http.StatusRequestEntityTooLarge)
		return
	}
	if len(data) == 0 {
		http.Error(w, "empty body", http.StatusBadRequest)
		return
	}

	var id int64
	if err := s.db.QueryRow(r.Context(),
		`INSERT INTO attachments (owner_id, data) VALUES ($1, $2) RETURNING id`,
		userID(r), data,
	).Scan(&id); err != nil {
		slog.Error("upload attachment", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	writeJSON(w, http.StatusCreated, map[string]int64{"id": id})
}

// GET /attachments/{id}: şifreli dosyayı döndürür. Anahtarı olmayan için
// rastgele bayttan ibarettir.
func (s *Server) downloadAttachment(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil {
		http.Error(w, "invalid id", http.StatusBadRequest)
		return
	}

	var data []byte
	err = s.db.QueryRow(r.Context(), `SELECT data FROM attachments WHERE id = $1`, id).Scan(&data)
	if errors.Is(err, pgx.ErrNoRows) {
		http.NotFound(w, r)
		return
	}
	if err != nil {
		slog.Error("download attachment", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/octet-stream")
	// Aynı id'nin içeriği hiç değişmez: telefon önbelleğe alabilir.
	w.Header().Set("Cache-Control", "private, max-age=31536000, immutable")
	w.Write(data)
}
