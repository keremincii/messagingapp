package api

import (
	"context"
	"fmt"
	"net/http/httptest"
	"net/url"
	"testing"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
)

func testServer(t *testing.T) *httptest.Server {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	pool, err := pgxpool.New(ctx, "postgres://chat:chat@localhost:5432/chat")
	if err != nil || pool.Ping(ctx) != nil {
		t.Skip("postgres çalışmıyor")
	}
	ts := httptest.NewServer(New(pool).Routes())
	t.Cleanup(func() { ts.Close(); pool.Close() })
	return ts
}

func TestSearchAndChats(t *testing.T) {
	ts := testServer(t)

	// Her çalıştırmada farklı isimler: eski test verisiyle karışmasın.
	p := fmt.Sprintf("t%d_", time.Now().UnixNano())
	x := register(t, ts.URL, p+"xavier")
	y := register(t, ts.URL, p+"yasemin")
	z := register(t, ts.URL, p+"zeynep")

	// --- Arama ---
	var found []user
	getJSON(t, ts.URL+"/users?q="+url.QueryEscape(p), x.Token, &found)
	if len(found) != 2 || found[0].ID != y.ID || found[1].ID != z.ID {
		t.Fatalf("arama: kendisi hariç yasemin ve zeynep bekleniyordu: %+v", found)
	}
	getJSON(t, ts.URL+"/users?q="+url.QueryEscape(p+"%"), x.Token, &found)
	if len(found) != 0 {
		t.Fatalf("%% joker sayılmamalı: %+v", found)
	}

	// --- Sohbet listesi ---
	sendMessage(t, ts.URL, x.Token, y.ID)
	sendMessage(t, ts.URL, y.Token, x.ID)
	sendMessage(t, ts.URL, y.Token, x.ID)
	last := sendMessage(t, ts.URL, z.Token, x.ID) // en son konuşulan: zeynep

	var chats []chat
	getJSON(t, ts.URL+"/chats", x.Token, &chats)
	if len(chats) != 2 {
		t.Fatalf("2 sohbet bekleniyordu: %+v", chats)
	}
	if chats[0].User.ID != z.ID || chats[0].LastMessage.ID != last || chats[0].Unread != 1 {
		t.Fatalf("ilk sohbet zeynep (1 okunmamış) olmalı: %+v", chats[0])
	}
	if chats[1].User.ID != y.ID || chats[1].Unread != 2 {
		t.Fatalf("ikinci sohbet yasemin (2 okunmamış) olmalı: %+v", chats[1])
	}
	if string(chats[1].LastMessage.Body) != "for-receiver" {
		t.Fatalf("x alıcı olduğu için alıcı kopyasını görmeli: %q", chats[1].LastMessage.Body)
	}

	// Yasemin'in listesinde x var; x'in ona attığı 1 mesaj okunmamış.
	getJSON(t, ts.URL+"/chats", y.Token, &chats)
	if len(chats) != 1 || chats[0].User.ID != x.ID || chats[0].Unread != 1 {
		t.Fatalf("yasemin: x ile 1 okunmamış bekleniyordu: %+v", chats)
	}
	if string(chats[0].LastMessage.Body) != "for-sender" {
		t.Fatalf("son mesajı yasemin attı, gönderen kopyasını görmeli: %q", chats[0].LastMessage.Body)
	}
}
