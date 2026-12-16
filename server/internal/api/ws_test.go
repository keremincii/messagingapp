package api

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/coder/websocket"
	"github.com/coder/websocket/wsjson"
	"github.com/jackc/pgx/v5/pgxpool"
)

// Bu test gerçek Postgres ister: docker compose up -d
//
// Senaryo: Alice bağlı → Bob bağlanır (Alice "çevrimiçi" görür) →
// Alice mesaj atar (Bob anında alır) → Bob okur (Alice mavi tik alır) →
// Bob çıkar (Alice "son görülme" alır).
func TestChatFlow(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	pool, err := pgxpool.New(ctx, "postgres://chat:chat@localhost:5432/chat")
	if err != nil || pool.Ping(ctx) != nil {
		t.Skip("postgres çalışmıyor")
	}
	defer pool.Close()

	ts := httptest.NewServer(New(pool).Routes())
	defer ts.Close()

	p := strconv.FormatInt(time.Now().UnixNano(), 10) // isimler benzersiz olmalı
	alice := register(t, ts.URL, "alice"+p)
	bob := register(t, ts.URL, "bob"+p)

	// Aynı isim, harfleri büyük olsa da reddedilir.
	body, _ := json.Marshal(registerRequest{DisplayName: "ALICE" + p, PublicKey: []byte("key")})
	resp, err := http.Post(ts.URL+"/register", "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusConflict {
		t.Fatalf("409 bekleniyordu: %d", resp.StatusCode)
	}

	aliceWS := dial(t, ctx, ts.URL, alice.Token)
	defer aliceWS.CloseNow()

	// 1) Bob bağlanınca Alice "çevrimiçi" olayını alır.
	bobWS := dial(t, ctx, ts.URL, bob.Token)
	defer bobWS.CloseNow()
	ev := readEvent(t, ctx, aliceWS)
	if ev.Type != "presence" || ev.UserID != bob.ID || ev.Online == nil || !*ev.Online {
		t.Fatalf("çevrimiçi olayı bekleniyordu: %+v", ev)
	}

	// 2) Alice mesaj atar, Bob kendi kopyasıyla anında alır.
	msgID := sendMessage(t, ts.URL, alice.Token, bob.ID)
	ev = readEvent(t, ctx, bobWS)
	if ev.Type != "message" || ev.Message.ID != msgID || string(ev.Message.Body) != "for-receiver" {
		t.Fatalf("mesaj olayı bekleniyordu: %+v", ev)
	}

	// 3) Bob okudu bilgisini gönderir, Alice mavi tik olayını alır.
	if err := wsjson.Write(ctx, bobWS, clientEvent{Type: "read", With: alice.ID, UpTo: msgID}); err != nil {
		t.Fatal(err)
	}
	ev = readEvent(t, ctx, aliceWS)
	if ev.Type != "read" || ev.UserID != bob.ID || ev.UpTo != msgID {
		t.Fatalf("okundu olayı bekleniyordu: %+v", ev)
	}

	// 4) Alice, Bob'un profilinde "çevrimiçi" görür.
	var u user
	getJSON(t, ts.URL+"/users/"+strconv.FormatInt(bob.ID, 10), alice.Token, &u)
	if !u.Online {
		t.Fatal("bob çevrimiçi görünmeli")
	}

	// 5) Bob çıkar, Alice "çevrimdışı + son görülme" olayını alır.
	bobWS.Close(websocket.StatusNormalClosure, "")
	ev = readEvent(t, ctx, aliceWS)
	if ev.Type != "presence" || ev.UserID != bob.ID || *ev.Online || ev.LastSeen == nil {
		t.Fatalf("çevrimdışı olayı bekleniyordu: %+v", ev)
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

func dial(t *testing.T, ctx context.Context, base, token string) *websocket.Conn {
	t.Helper()
	c, _, err := websocket.Dial(ctx, "ws"+strings.TrimPrefix(base, "http")+"/ws", &websocket.DialOptions{
		HTTPHeader: http.Header{"Authorization": {"Bearer " + token}},
	})
	if err != nil {
		t.Fatal("dial:", err)
	}
	time.Sleep(50 * time.Millisecond) // hub'a kaydolması için
	return c
}

func readEvent(t *testing.T, ctx context.Context, c *websocket.Conn) event {
	t.Helper()
	var ev event
	if err := wsjson.Read(ctx, c, &ev); err != nil {
		t.Fatal("read:", err)
	}
	return ev
}

func sendMessage(t *testing.T, base, token string, to int64) int64 {
	t.Helper()
	body, _ := json.Marshal(sendRequest{
		ReceiverID:      to,
		BodyForReceiver: []byte("for-receiver"),
		BodyForSender:   []byte("for-sender"),
	})
	req, _ := http.NewRequest("POST", base+"/messages", bytes.NewReader(body))
	req.Header.Set("Authorization", "Bearer "+token)
	resp, err := http.DefaultClient.Do(req)
	if err != nil || resp.StatusCode != http.StatusCreated {
		t.Fatalf("send: %v", err)
	}
	defer resp.Body.Close()
	var m message
	json.NewDecoder(resp.Body).Decode(&m)
	return m.ID
}

func getJSON(t *testing.T, url, token string, v any) {
	t.Helper()
	req, _ := http.NewRequest("GET", url, nil)
	req.Header.Set("Authorization", "Bearer "+token)
	resp, err := http.DefaultClient.Do(req)
	if err != nil || resp.StatusCode != http.StatusOK {
		t.Fatalf("get %s: %v", url, err)
	}
	defer resp.Body.Close()
	json.NewDecoder(resp.Body).Decode(v)
}
