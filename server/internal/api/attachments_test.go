package api

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"testing"
	"time"
)

func TestAttachments(t *testing.T) {
	ts := testServer(t)
	u := register(t, ts.URL, fmt.Sprintf("t%d_ek", time.Now().UnixNano()))

	do := func(method, path, token string, body []byte) *http.Response {
		req, _ := http.NewRequest(method, ts.URL+path, bytes.NewReader(body))
		if token != "" {
			req.Header.Set("Authorization", "Bearer "+token)
		}
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		t.Cleanup(func() { resp.Body.Close() })
		return resp
	}

	if resp := do("POST", "/attachments", "", []byte("x")); resp.StatusCode != http.StatusUnauthorized {
		t.Fatalf("tokensız yükleme: %d", resp.StatusCode)
	}
	if resp := do("POST", "/attachments", u.Token, nil); resp.StatusCode != http.StatusBadRequest {
		t.Fatalf("boş yükleme: %d", resp.StatusCode)
	}
	if resp := do("POST", "/attachments", u.Token, make([]byte, maxAttachment+1)); resp.StatusCode != http.StatusRequestEntityTooLarge {
		t.Fatalf("büyük yükleme: %d", resp.StatusCode)
	}

	data := []byte{0, 1, 2, 255, 254}
	resp := do("POST", "/attachments", u.Token, data)
	if resp.StatusCode != http.StatusCreated {
		t.Fatalf("yükleme: %d", resp.StatusCode)
	}
	var created struct{ ID int64 }
	json.NewDecoder(resp.Body).Decode(&created)

	resp = do("GET", fmt.Sprintf("/attachments/%d", created.ID), u.Token, nil)
	got, _ := io.ReadAll(resp.Body)
	if resp.StatusCode != http.StatusOK || !bytes.Equal(got, data) {
		t.Fatalf("indirme: %d %v", resp.StatusCode, got)
	}
	if resp := do("GET", "/attachments/999999999", u.Token, nil); resp.StatusCode != http.StatusNotFound {
		t.Fatalf("olmayan ek: %d", resp.StatusCode)
	}
}
