// bot: Tek emülatörle demo yapabilmek için karşı tarafta konuşan istemci.
//
// Gerçek bir telefon gibi davranır: kendi Tink anahtarını üretir, kayıt olur,
// WebSocket'e bağlanır; gelen mesajı çözer, okundu bilgisi gönderir ve
// şifreli bir cevap yollar. Sunucu yine hiçbir mesajı okuyamaz.
//
//	go run ./cmd/bot -name "Demo Bot"
package main

import (
	"bytes"
	"context"
	"encoding/json"
	"flag"
	"fmt"
	"log"
	"net/http"
	"strings"
	"time"

	"github.com/coder/websocket"
	"github.com/coder/websocket/wsjson"
	"github.com/tink-crypto/tink-go/v2/hybrid"
	"github.com/tink-crypto/tink-go/v2/keyset"
	"github.com/tink-crypto/tink-go/v2/tink"
)

// Android'deki Crypto.CONTEXT ile aynı olmalı.
var contextInfo = []byte("mesajlas-v1")

type message struct {
	ID       int64  `json:"id"`
	SenderID int64  `json:"sender_id"`
	Body     []byte `json:"body"`
}

type event struct {
	Type    string   `json:"type"`
	Message *message `json:"message"`
}

type client struct {
	base  string
	token string
}

func (c *client) call(method, path string, in, out any) error {
	var body bytes.Buffer
	if in != nil {
		if err := json.NewEncoder(&body).Encode(in); err != nil {
			return err
		}
	}
	req, err := http.NewRequest(method, c.base+path, &body)
	if err != nil {
		return err
	}
	if c.token != "" {
		req.Header.Set("Authorization", "Bearer "+c.token)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode >= 300 {
		return fmt.Errorf("%s %s: %s", method, path, resp.Status)
	}
	if out == nil {
		return nil
	}
	return json.NewDecoder(resp.Body).Decode(out)
}

func encrypterFor(publicKey []byte) (tink.HybridEncrypt, error) {
	h, err := keyset.ReadWithNoSecrets(keyset.NewBinaryReader(bytes.NewReader(publicKey)))
	if err != nil {
		return nil, err
	}
	return hybrid.NewHybridEncrypt(h)
}

func main() {
	name := flag.String("name", "Demo Bot", "görünen isim")
	base := flag.String("url", "http://localhost:8080", "sunucu adresi")
	flag.Parse()

	// 1) Anahtar çifti üret (telefondaki AndroidKeysetManager'ın yaptığı iş).
	priv, err := keyset.NewHandle(hybrid.DHKEM_X25519_HKDF_SHA256_HKDF_SHA256_AES_256_GCM_Key_Template())
	if err != nil {
		log.Fatal(err)
	}
	pub, err := priv.Public()
	if err != nil {
		log.Fatal(err)
	}
	var pubBytes bytes.Buffer
	if err := pub.WriteWithNoSecrets(keyset.NewBinaryWriter(&pubBytes)); err != nil {
		log.Fatal(err)
	}
	dec, err := hybrid.NewHybridDecrypt(priv)
	if err != nil {
		log.Fatal(err)
	}
	self, err := encrypterFor(pubBytes.Bytes())
	if err != nil {
		log.Fatal(err)
	}

	// 2) Kayıt ol.
	c := &client{base: strings.TrimSuffix(*base, "/")}
	var reg struct {
		ID    int64  `json:"id"`
		Token string `json:"token"`
	}
	if err := c.call("POST", "/register", map[string]any{"display_name": *name, "public_key": pubBytes.Bytes()}, &reg); err != nil {
		log.Fatal(err)
	}
	c.token = reg.Token
	log.Printf("%q olarak kayıt olundu (id=%d). Uygulamadan bu ismi arayıp yaz.", *name, reg.ID)

	// 3) WebSocket'e bağlan ve gelen mesajlara cevap ver.
	ctx := context.Background()
	ws, _, err := websocket.Dial(ctx, "ws"+strings.TrimPrefix(c.base, "http")+"/ws", &websocket.DialOptions{
		HTTPHeader: http.Header{"Authorization": {"Bearer " + c.token}},
	})
	if err != nil {
		log.Fatal(err)
	}
	defer ws.CloseNow()

	for {
		var ev event
		if err := wsjson.Read(ctx, ws, &ev); err != nil {
			log.Fatal("bağlantı koptu: ", err)
		}
		if ev.Type != "message" || ev.Message == nil {
			continue
		}
		m := ev.Message

		text, err := dec.Decrypt(m.Body, contextInfo)
		if err != nil {
			log.Println("çözülemedi:", err)
			continue
		}
		log.Printf("<- %d: %s", m.SenderID, text)

		// Biraz "okuyormuş" gibi bekle, sonra mavi tik.
		time.Sleep(time.Second)
		wsjson.Write(ctx, ws, map[string]any{"type": "read", "with": m.SenderID, "up_to": m.ID})

		// Göndereni bul, cevabı onun ve kendi anahtarımla şifrele.
		var sender struct {
			PublicKey []byte `json:"public_key"`
		}
		if err := c.call("GET", fmt.Sprintf("/users/%d", m.SenderID), nil, &sender); err != nil {
			log.Println(err)
			continue
		}
		to, err := encrypterFor(sender.PublicKey)
		if err != nil {
			log.Println(err)
			continue
		}
		reply := []byte("🤖 Aldım: " + string(text))
		forReceiver, _ := to.Encrypt(reply, contextInfo)
		forSender, _ := self.Encrypt(reply, contextInfo)

		time.Sleep(time.Second)
		if err := c.call("POST", "/messages", map[string]any{
			"receiver_id": m.SenderID, "body_for_receiver": forReceiver, "body_for_sender": forSender,
		}, nil); err != nil {
			log.Println(err)
			continue
		}
		log.Printf("-> %d: %s", m.SenderID, reply)
	}
}
