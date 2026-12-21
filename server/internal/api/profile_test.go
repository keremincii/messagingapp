package api

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net/http"
	"strings"
	"testing"
	"time"
)

func TestProfile(t *testing.T) {
	ts := testServer(t)
	p := fmt.Sprintf("t%d_", time.Now().UnixNano())
	a := register(t, ts.URL, p+"ali")
	b := register(t, ts.URL, p+"banu")

	do := func(method, path, token, body string) *http.Response {
		req, _ := http.NewRequest(method, ts.URL+path, bytes.NewBufferString(body))
		req.Header.Set("Authorization", "Bearer "+token)
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		t.Cleanup(func() { resp.Body.Close() })
		return resp
	}

	var photo struct{ ID int64 }
	json.NewDecoder(do("POST", "/attachments", a.Token, "jpeg").Body).Decode(&photo)

	body := fmt.Sprintf(`{"status":" Derste ","avatar_id":%d}`, photo.ID)
	if resp := do("PUT", "/me", a.Token, body); resp.StatusCode != http.StatusOK {
		t.Fatalf("profil güncelleme: %d", resp.StatusCode)
	}

	// Karşı taraf hem profilde hem aramada görür.
	var u user
	getJSON(t, fmt.Sprintf("%s/users/%d", ts.URL, a.ID), b.Token, &u)
	if u.Status != "Derste" || u.AvatarID == nil || *u.AvatarID != photo.ID {
		t.Fatalf("yeni profil bekleniyordu: %+v", u)
	}
	var found []user
	getJSON(t, ts.URL+"/users?q="+p+"ali", b.Token, &found)
	if len(found) != 1 || found[0].Status != "Derste" || found[0].AvatarID == nil {
		t.Fatalf("aramada profil bekleniyordu: %+v", found)
	}
	sendMessage(t, ts.URL, b.Token, a.ID)
	var chats []chat
	getJSON(t, ts.URL+"/chats", b.Token, &chats)
	if len(chats) != 1 || chats[0].User.Status != "Derste" || chats[0].User.AvatarID == nil {
		t.Fatalf("sohbet listesinde profil bekleniyordu: %+v", chats)
	}

	// Başkasının dosyası ve çok uzun durum reddedilir.
	if resp := do("PUT", "/me", b.Token, body); resp.StatusCode != http.StatusBadRequest {
		t.Fatalf("başkasının fotoğrafı: %d", resp.StatusCode)
	}
	long := `{"status":"` + strings.Repeat("ş", maxStatus+1) + `","avatar_id":null}`
	if resp := do("PUT", "/me", a.Token, long); resp.StatusCode != http.StatusBadRequest {
		t.Fatalf("uzun durum: %d", resp.StatusCode)
	}

	// null fotoğrafı kaldırır.
	do("PUT", "/me", a.Token, `{"status":"","avatar_id":null}`)
	getJSON(t, ts.URL+"/me", a.Token, &u)
	if u.Status != "" || u.AvatarID != nil {
		t.Fatalf("boş profil bekleniyordu: %+v", u)
	}
}
