package api

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"testing"
	"time"

	"github.com/coder/websocket/wsjson"
	"github.com/jackc/pgx/v5/pgxpool"
)

// call, isteği atar; durum kodunu ve cevabı döndürür.
func call(t *testing.T, method, url, token string, body any) (int, []byte) {
	t.Helper()
	data, ok := body.([]byte)
	if !ok {
		data, _ = json.Marshal(body)
	}
	req, _ := http.NewRequest(method, url, bytes.NewReader(data))
	req.Header.Set("Authorization", "Bearer "+token)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	out, _ := io.ReadAll(resp.Body)
	return resp.StatusCode, out
}

func TestTypingAndDelete(t *testing.T) {
	ts := testServer(t)
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	p := fmt.Sprintf("t%d_", time.Now().UnixNano())
	a := register(t, ts.URL, p+"ali")
	b := register(t, ts.URL, p+"banu")
	bWS := dial(t, ctx, ts.URL, b.Token)
	defer bWS.CloseNow()
	aWS := dial(t, ctx, ts.URL, a.Token)
	defer aWS.CloseNow()
	readEvent(t, ctx, bWS) // ali çevrimiçi oldu

	// Yazıyor bilgisi karşı tarafa gider.
	if err := wsjson.Write(ctx, aWS, clientEvent{Type: "typing", With: b.ID}); err != nil {
		t.Fatal(err)
	}
	if ev := readEvent(t, ctx, bWS); ev.Type != "typing" || ev.UserID != a.ID {
		t.Fatalf("yazıyor olayı bekleniyordu: %+v", ev)
	}

	id := sendMessage(t, ts.URL, a.Token, b.ID)
	readEvent(t, ctx, bWS)
	url := fmt.Sprintf("%s/messages/%d", ts.URL, id)

	// Alıcı silemez, gönderen silebilir.
	if code, _ := call(t, "DELETE", url, b.Token, nil); code != http.StatusNotFound {
		t.Fatalf("alıcı silememeli: %d", code)
	}
	if code, _ := call(t, "DELETE", url, a.Token, nil); code != http.StatusOK {
		t.Fatalf("silme: %d", code)
	}
	ev := readEvent(t, ctx, bWS)
	if ev.Type != "update" || ev.Message.ID != id || !ev.Message.Deleted || ev.Message.Body == nil || len(ev.Message.Body) != 0 {
		t.Fatalf("silindi olayı bekleniyordu: %+v", ev)
	}
	var msgs []message
	getJSON(t, fmt.Sprintf("%s/messages?with=%d", ts.URL, a.ID), b.Token, &msgs)
	if len(msgs) != 1 || !msgs[0].Deleted || len(msgs[0].Body) != 0 {
		t.Fatalf("içeriği boş, silinmiş mesaj bekleniyordu: %+v", msgs)
	}
	var chats []chat
	getJSON(t, ts.URL+"/chats", b.Token, &chats)
	if len(chats) != 1 || !chats[0].LastMessage.Deleted {
		t.Fatalf("sohbet listesinde silinmiş görünmeli: %+v", chats)
	}
}

func TestStories(t *testing.T) {
	ts := testServer(t)
	p := fmt.Sprintf("t%d_", time.Now().UnixNano())
	a := register(t, ts.URL, p+"ali")
	b := register(t, ts.URL, p+"banu")
	c := register(t, ts.URL, p+"cem")

	upload := func() int64 {
		var f struct{ ID int64 }
		_, out := call(t, "POST", ts.URL+"/attachments", a.Token, []byte("sifreli"))
		json.Unmarshal(out, &f)
		return f.ID
	}
	list := func(token string) (s []story) {
		getJSON(t, ts.URL+"/stories", token, &s)
		return s
	}
	photo := upload()
	req := storyRequest{AttachmentID: photo, Keys: []storyKey{{a.ID, []byte("ali-key")}, {b.ID, []byte("banu-key")}}}

	// Başkasının fotoğrafıyla hikaye olmaz.
	if code, _ := call(t, "POST", ts.URL+"/stories", b.Token, req); code != http.StatusBadRequest {
		t.Fatalf("başkasının fotoğrafı: %d", code)
	}
	if code, out := call(t, "POST", ts.URL+"/stories", a.Token, req); code != http.StatusCreated {
		t.Fatalf("hikaye: %d %s", code, out)
	}

	// Banu kendi anahtarını görür, Cem hiçbir şey görmez.
	got := list(b.Token)
	if len(got) != 1 || got[0].UserID != a.ID || string(got[0].Body) != "banu-key" {
		t.Fatalf("banu: %+v", got)
	}
	if got := list(c.Token); len(got) != 0 {
		t.Fatalf("cem görmemeli: %+v", got)
	}

	// Sadece sahibi siler, fotoğraf da gider.
	url := fmt.Sprintf("%s/stories/%d", ts.URL, got[0].ID)
	if code, _ := call(t, "DELETE", url, b.Token, nil); code != http.StatusNotFound {
		t.Fatalf("banu silememeli: %d", code)
	}
	if code, _ := call(t, "DELETE", url, a.Token, nil); code != http.StatusNoContent {
		t.Fatalf("silme: %d", code)
	}
	if code, _ := call(t, "GET", fmt.Sprintf("%s/attachments/%d", ts.URL, photo), a.Token, nil); code != http.StatusNotFound {
		t.Fatalf("fotoğraf silinmeliydi: %d", code)
	}

	// 24 saati geçen hikaye kaybolur, fotoğrafı da silinir.
	req.AttachmentID = upload()
	call(t, "POST", ts.URL+"/stories", a.Token, req)
	pool, err := pgxpool.New(context.Background(), "postgres://chat:chat@localhost:5432/chat")
	if err != nil {
		t.Fatal(err)
	}
	defer pool.Close()
	if _, err := pool.Exec(context.Background(),
		`UPDATE stories SET created_at = now() - interval '25 hours' WHERE attachment_id = $1`, req.AttachmentID); err != nil {
		t.Fatal(err)
	}
	if got := list(b.Token); len(got) != 0 {
		t.Fatalf("eski hikaye görünmemeli: %+v", got)
	}
	if code, _ := call(t, "GET", fmt.Sprintf("%s/attachments/%d", ts.URL, req.AttachmentID), a.Token, nil); code != http.StatusNotFound {
		t.Fatalf("eski fotoğraf silinmeliydi: %d", code)
	}
}
