package api

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/coder/websocket"
	"github.com/coder/websocket/wsjson"
	"github.com/jackc/pgx/v5/pgxpool"
)

// Bu test gerçek Postgres ister: docker compose up -d
func TestMessageIsPushedOverWebSocket(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	pool, err := pgxpool.New(ctx, "postgres://chat:chat@localhost:5432/chat")
	if err != nil || pool.Ping(ctx) != nil {
		t.Skip("postgres çalışmıyor")
	}
	defer pool.Close()

	ts := httptest.NewServer(New(pool).Routes())
	defer ts.Close()

	alice := register(t, ts.URL, "alice")
	bob := register(t, ts.URL, "bob")

	// Bob WebSocket ile bağlanır.
	wsURL := "ws" + strings.TrimPrefix(ts.URL, "http") + "/ws"
	c, _, err := websocket.Dial(ctx, wsURL, &websocket.DialOptions{
		HTTPHeader: http.Header{"Authorization": {"Bearer " + bob.Token}},
	})
	if err != nil {
		t.Fatal("dial:", err)
	}
	defer c.CloseNow()
	time.Sleep(100 * time.Millisecond) // hub'a kaydolması için

	// Alice, Bob'a mesaj gönderir.
	body, _ := json.Marshal(sendRequest{
		ReceiverID:      bob.ID,
		BodyForReceiver: []byte("for-bob"),
		BodyForSender:   []byte("for-alice"),
	})
	req, _ := http.NewRequest("POST", ts.URL+"/messages", bytes.NewReader(body))
	req.Header.Set("Authorization", "Bearer "+alice.Token)
	resp, err := http.DefaultClient.Do(req)
	if err != nil || resp.StatusCode != http.StatusCreated {
		t.Fatalf("send: %v %v", err, resp.Status)
	}
	resp.Body.Close()

	// Bob mesajı anında, kendi kopyasıyla almalı.
	var ev event
	if err := wsjson.Read(ctx, c, &ev); err != nil {
		t.Fatal("read:", err)
	}
	if ev.Type != "message" || ev.Message.SenderID != alice.ID || string(ev.Message.Body) != "for-bob" {
		t.Fatalf("beklenmeyen olay: %+v %+v", ev, ev.Message)
	}
}

func register(t *testing.T, base, name string) registerResponse {
	t.Helper()
	body, _ := json.Marshal(registerRequest{DisplayName: name, PublicKey: []byte("key")})
	resp, err := http.Post(base+"/register", "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	var r registerResponse
	json.NewDecoder(resp.Body).Decode(&r)
	return r
}
