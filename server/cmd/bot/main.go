// bot: tek emülatörle demo için mesajları çözüp şifreli cevap veren istemci.
package main

import (
	"bytes"
	"context"
	"crypto/aes"
	"crypto/cipher"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"image"
	_ "image/jpeg"
	"io"
	"log"
	"net/http"
	"os"
	"strings"
	"time"

	"github.com/coder/websocket"
	"github.com/coder/websocket/wsjson"
	"github.com/tink-crypto/tink-go/v2/hybrid"
	"github.com/tink-crypto/tink-go/v2/insecurecleartextkeyset"
	"github.com/tink-crypto/tink-go/v2/keyset"
	"github.com/tink-crypto/tink-go/v2/tink"
)

// Android'deki Crypto.CONTEXT ile aynı olmalı.
var contextInfo = []byte("messagingapp-v1")

type message struct {
	ID       int64  `json:"id"`
	SenderID int64  `json:"sender_id"`
	Body     []byte `json:"body"`
}

type event struct {
	Type    string   `json:"type"`
	Message *message `json:"message"`
}

// state, botun diskte sakladığı kimliği (sadece demo için).
type state struct {
	ID     int64  `json:"id"`
	Token  string `json:"token"`
	Keyset []byte `json:"keyset"`
}

type bot struct {
	base   string
	token  string
	dec    tink.HybridDecrypt
	self   tink.HybridEncrypt // kendi public key'imle (gönderen kopyası)
	pubKey []byte
}

func main() {
	name := flag.String("name", "Demo Bot", "görünen isim")
	base := flag.String("url", "http://localhost:8080", "sunucu adresi")
	stateFile := flag.String("state", "bot-state.json", "kimliğin saklandığı dosya")
	flag.Parse()

	b, err := loadOrRegister(strings.TrimSuffix(*base, "/"), *name, *stateFile)
	if err != nil {
		log.Fatal(err)
	}

	// Sunucu yeniden başlarsa ya da bağlantı koparsa tekrar bağlan.
	for {
		err := b.serve(context.Background())
		log.Println("bağlantı koptu, 3 sn sonra tekrar denenecek:", err)
		time.Sleep(3 * time.Second)
	}
}

func loadOrRegister(base, name, stateFile string) (*bot, error) {
	var st state
	data, err := os.ReadFile(stateFile)
	switch {
	case err == nil:
		if err := json.Unmarshal(data, &st); err != nil {
			return nil, err
		}
	case errors.Is(err, os.ErrNotExist):
		// İlk çalıştırma: anahtar üret (telefondaki AndroidKeysetManager'ın işi).
		h, err := keyset.NewHandle(hybrid.DHKEM_X25519_HKDF_SHA256_HKDF_SHA256_AES_256_GCM_Key_Template())
		if err != nil {
			return nil, err
		}
		var buf bytes.Buffer
		if err := insecurecleartextkeyset.Write(h, keyset.NewBinaryWriter(&buf)); err != nil {
			return nil, err
		}
		st.Keyset = buf.Bytes()
	default:
		return nil, err
	}

	priv, err := insecurecleartextkeyset.Read(keyset.NewBinaryReader(bytes.NewReader(st.Keyset)))
	if err != nil {
		return nil, err
	}
	pub, err := priv.Public()
	if err != nil {
		return nil, err
	}
	var pubBuf bytes.Buffer
	if err := pub.WriteWithNoSecrets(keyset.NewBinaryWriter(&pubBuf)); err != nil {
		return nil, err
	}
	dec, err := hybrid.NewHybridDecrypt(priv)
	if err != nil {
		return nil, err
	}
	self, err := hybrid.NewHybridEncrypt(pub)
	if err != nil {
		return nil, err
	}
	b := &bot{base: base, token: st.Token, dec: dec, self: self, pubKey: pubBuf.Bytes()}

	if st.Token == "" {
		var reg struct {
			ID    int64  `json:"id"`
			Token string `json:"token"`
		}
		if err := b.call("POST", "/register", map[string]any{"display_name": name, "public_key": b.pubKey}, &reg); err != nil {
			return nil, err
		}
		st.ID, st.Token, b.token = reg.ID, reg.Token, reg.Token
		data, _ := json.Marshal(st)
		if err := os.WriteFile(stateFile, data, 0o600); err != nil {
			return nil, err
		}
		log.Printf("%q olarak kayıt olundu (id=%d).", name, st.ID)
	} else {
		log.Printf("kayıtlı kimlikle devam ediliyor (id=%d).", st.ID)
	}
	return b, nil
}

// serve, WebSocket'e bağlanır ve bağlantı kopana kadar mesajlara cevap verir.
func (b *bot) serve(ctx context.Context) error {
	ws, _, err := websocket.Dial(ctx, "ws"+strings.TrimPrefix(b.base, "http")+"/ws", &websocket.DialOptions{
		HTTPHeader: http.Header{"Authorization": {"Bearer " + b.token}},
	})
	if err != nil {
		return err
	}
	defer ws.CloseNow()
	log.Println("bağlandı, mesaj bekleniyor. Uygulamadan bu ismi arayıp yaz.")

	for {
		var ev event
		if err := wsjson.Read(ctx, ws, &ev); err != nil {
			return err
		}
		if ev.Type == "message" && ev.Message != nil {
			if err := b.reply(ctx, ws, ev.Message); err != nil {
				log.Println(err)
			}
		}
	}
}

func (b *bot) reply(ctx context.Context, ws *websocket.Conn, m *message) error {
	text, err := b.dec.Decrypt(m.Body, contextInfo)
	if err != nil {
		return fmt.Errorf("çözülemedi: %w", err)
	}
	log.Printf("<- %d: %q", m.SenderID, text)

	reply, err := b.answer(text)
	if err != nil {
		return err
	}

	// Biraz "okuyormuş" gibi bekle, sonra mavi tik.
	time.Sleep(time.Second)
	if err := wsjson.Write(ctx, ws, map[string]any{"type": "read", "with": m.SenderID, "up_to": m.ID}); err != nil {
		return err
	}

	if reply == nil {
		return nil // tepkiye cevap yazma
	}
	if err := wsjson.Write(ctx, ws, map[string]any{"type": "typing", "with": m.SenderID}); err != nil {
		return err
	}

	// Göndereni bul, cevabı onun ve kendi anahtarımla şifrele.
	var sender struct {
		PublicKey []byte `json:"public_key"`
	}
	if err := b.call("GET", fmt.Sprintf("/users/%d", m.SenderID), nil, &sender); err != nil {
		return err
	}
	h, err := keyset.ReadWithNoSecrets(keyset.NewBinaryReader(bytes.NewReader(sender.PublicKey)))
	if err != nil {
		return err
	}
	to, err := hybrid.NewHybridEncrypt(h)
	if err != nil {
		return err
	}
	forReceiver, err := to.Encrypt(reply, contextInfo)
	if err != nil {
		return err
	}
	forSender, err := b.self.Encrypt(reply, contextInfo)
	if err != nil {
		return err
	}

	time.Sleep(2 * time.Second) // "yazıyor…" görünsün
	if err := b.call("POST", "/messages", map[string]any{
		"receiver_id": m.SenderID, "body_for_receiver": forReceiver, "body_for_sender": forSender,
	}, nil); err != nil {
		return err
	}
	log.Printf("-> %d: %s", m.SenderID, reply)
	return nil
}

// Android'deki Content ile aynı işaretler: mesajın ilk karakteri türünü söyler.
const (
	markImage    = 0x01
	markAudio    = 0x02
	markReply    = 0x04
	markReaction = 0x05
)

// fileRef, şifreli bir dosyanın (fotoğraf ya da ses) numarası ve anahtarı.
type fileRef struct {
	ID      int64  `json:"id"`
	Key     []byte `json:"key"`
	Seconds int    `json:"seconds"` // sadece ses
}

// answer, gelen mesajın türüne göre cevabı hazırlar.
func (b *bot) answer(text []byte) ([]byte, error) {
	if len(text) == 0 {
		return []byte("🤖 Boş mesaj aldım"), nil
	}
	switch text[0] {
	case markImage, markAudio:
		var ref fileRef
		if err := json.Unmarshal(text[1:], &ref); err != nil {
			return nil, err
		}
		data, err := b.openFile(ref)
		if err != nil {
			return nil, err
		}
		if text[0] == markAudio {
			return fmt.Appendf(nil, "🤖 Sesli mesajı aldım ve çözdüm: %d sn, %d KB", ref.Seconds, len(data)/1024), nil
		}
		cfg, _, err := image.DecodeConfig(bytes.NewReader(data))
		if err != nil {
			return nil, err
		}
		return fmt.Appendf(nil, "🤖 Fotoğrafı aldım ve çözdüm: %dx%d, %d KB", cfg.Width, cfg.Height, len(data)/1024), nil
	case markReaction:
		return nil, nil
	case markReply:
		var r struct {
			Text string `json:"text"`
		}
		if err := json.Unmarshal(text[1:], &r); err != nil {
			return nil, err
		}
		return []byte("🤖 Yanıtını aldım: " + r.Text), nil
	default:
		return []byte("🤖 Aldım: " + string(text)), nil
	}
}

// openFile, şifreli dosyayı indirip çözer.
func (b *bot) openFile(ref fileRef) ([]byte, error) {
	req, _ := http.NewRequest("GET", fmt.Sprintf("%s/attachments/%d", b.base, ref.ID), nil)
	req.Header.Set("Authorization", "Bearer "+b.token)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	sealed, err := io.ReadAll(resp.Body)
	if err != nil {
		return nil, err
	}

	block, err := aes.NewCipher(ref.Key)
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	if len(sealed) < gcm.NonceSize() {
		return nil, errors.New("ek çok kısa")
	}
	data, err := gcm.Open(nil, sealed[:gcm.NonceSize()], sealed[gcm.NonceSize():], nil)
	if err != nil {
		return nil, fmt.Errorf("dosya çözülemedi: %w", err)
	}
	return data, nil
}

func (b *bot) call(method, path string, in, out any) error {
	var body bytes.Buffer
	if in != nil {
		if err := json.NewEncoder(&body).Encode(in); err != nil {
			return err
		}
	}
	req, err := http.NewRequest(method, b.base+path, &body)
	if err != nil {
		return err
	}
	if b.token != "" {
		req.Header.Set("Authorization", "Bearer "+b.token)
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
