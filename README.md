# MessagingApp

Uçtan uca şifreli, anlık mesajlaşma uygulaması. Android istemcisi Kotlin + Jetpack Compose ile, sunucusu Go ile yazılmıştır.

Kullanıcı uygulamayı açar, kendine bir isim verir ve hemen mesajlaşmaya başlar; telefon numarası, e-posta ya da şifre gerekmez. Mesajlar telefonda şifrelenir. Sunucu yalnızca şifreli veriyi saklar ve iletir, hiçbir mesajın içeriğini okuyamaz.

## Özellikler

- **Şifresiz kayıt:** İsim yeterli. Cihaza özel bir erişim anahtarı (token) verilir.
- **Uçtan uca şifreleme (E2E):** Google Tink ile HPKE (X25519 + HKDF-SHA256 + AES-256-GCM). Gizli anahtar Android Keystore korumasında, cihazdan hiç çıkmaz.
- **Anlık mesajlaşma:** WebSocket üzerinden. Bağlantı koparsa uygulama kendiliğinden yeniden bağlanır ve kaçırılan mesajları çeker.
- **Çevrimdışı çalışma:** Sohbetler ve mesajlar telefondaki Room veritabanında (şifreli halde) saklanır; internet yokken de görüntülenir.
- **Fotoğraf gönderme:** Fotoğraf telefonda küçültülür, her fotoğrafa özel rastgele bir AES-256-GCM anahtarıyla şifrelenip sunucuya yüklenir. Anahtar, uçtan uca şifreli mesajın içinde karşı tarafa gider; sunucu fotoğrafı göremez.
- **Sesli mesaj:** Ses telefonda kaydedilir ve fotoğraf gibi şifrelenip gönderilir.
- **Emoji klavyesi**, kameradan ya da galeriden fotoğraf
- **Yanıt ve tepki:** Mesaja basılı tutunca açılır. İkisi de uçtan uca şifreli mesaj olarak gider.
- **Herkesten silme:** Şifreli içerik sunucudan da silinir.
- **Hikaye:** 24 saat görünen şifreli fotoğraf. Anahtarı, sohbet edilen her kişi için ayrı şifrelenir.
- **Profil fotoğrafı ve durum yazısı** (herkese açık, şifresiz)
- **"Yazıyor…" bilgisi**
- **Okundu bilgisi:** Gönderildi (✓) ve okundu (mavi ✓✓) işaretleri.
- **Çevrimiçi durumu ve son görülme**
- **Sohbet listesi:** Son mesaj, okunmamış mesaj sayısı, en son konuşulan en üstte.
- **Kullanıcı arama:** Yeni sohbet başlatmak için isimle arama.
- **Karanlık mod:** Telefonun tema ayarını takip eder.

## Kullanılan Teknolojiler

| Katman | Teknoloji |
|---|---|
| Android arayüzü | Kotlin, Jetpack Compose, Material 3, Navigation Compose |
| Android mimarisi | MVVM + Repository, elle bağımlılık enjeksiyonu |
| Yerel veritabanı | Room (SQLite), Kotlin Flow |
| Ağ | Retrofit, OkHttp (REST + WebSocket), kotlinx.serialization |
| Şifreleme | Google Tink (HPKE), Android Keystore |
| Sunucu | Go 1.27, `net/http`, `coder/websocket` |
| Veritabanı | PostgreSQL 17, `pgx` sürücüsü |
| Kurulum | Docker, Docker Compose, Caddy (otomatik HTTPS), Hetzner VPS |

## Mimari

```
┌──────────────── Android ────────────────┐          ┌────────── Sunucu (Go) ──────────┐
│ Compose ekranları                        │          │                                 │
│   ↕ durum / olay                         │  REST    │  HTTP handler'ları              │
│ ViewModel'ler ──▶ Api (Retrofit) ────────┼─────────▶│   (kayıt, arama, mesaj, sohbet) │
│              ──▶ Realtime (WebSocket) ◀──┼─────────▶│  Hub (çevrimiçi bağlantılar)    │
│              ──▶ Crypto (Tink HPKE)      │  WS      │            │                    │
│              ──▶ Session (token)         │          │            ▼                    │
└──────────────────────────────────────────┘          │     PostgreSQL (şifreli veri)   │
                                                      └─────────────────────────────────┘
```

**Bir mesajın yolculuğu:**
1. Gönderen telefon, alıcının public key'ini sunucudan alır.
2. Mesaj iki kez şifrelenir: alıcının anahtarıyla (alıcı okusun diye) ve gönderenin kendi anahtarıyla (gönderen geçmişte görebilsin diye).
3. Sunucu şifreli iki kopyayı veritabanına yazar. Alıcı çevrimiçiyse mesajı WebSocket ile anında iletir.
4. Alıcı mesajı kendi gizli anahtarıyla çözer ve sunucuya "okundu" bilgisi gönderir. Sunucu bunu gönderene iletir.

## Proje Yapısı

```
messagingapp/
├── docker-compose.yml          # PostgreSQL
├── server/                     # Go sunucusu
│   ├── cmd/api/                # sunucunun giriş noktası
│   ├── cmd/bot/                # demo için şifreli konuşan test botu
│   ├── internal/api/           # handler'lar, middleware, WebSocket hub'ı, testler
│   └── migrations/             # veritabanı şeması
└── android/                    # Android uygulaması
    └── app/src/main/java/com/keremincii/messagingapp/
        ├── data/               # Api, ChatRepository, Crypto, Realtime, Session, Room
        └── ui/                 # register, chats, search, chat, profile, stories ekranları
```

## Kurulum ve Çalıştırma

### Gereksinimler
- Docker Desktop
- Go 1.27+
- Android Studio (JDK 17, Android SDK 37)

### 1. Veritabanı
```bash
docker compose up -d
```
Tablolar, `server/migrations` klasöründeki dosyalardan ilk açılışta otomatik oluşturulur.

### 2. Sunucu
```bash
cd server
go run ./cmd/api
```
Sunucu `:8080` portunda çalışır. Varsayılan dışında bir veritabanı kullanmak için `DATABASE_URL` ortam değişkenini ayarlayın.

Testleri çalıştırmak için (veritabanı açık olmalı):
```bash
go test ./...
```

### 3. Android uygulaması
1. Android Studio'da `android/` klasörünü açın.
2. **Run** ile uygulamayı çalıştırın. Uygulama varsayılan olarak yayındaki sunucuya (`https://195-201-220-222.sslip.io`) bağlanır.

> Yerel sunucuyla denemek için `android/app/build.gradle.kts` içindeki `BASE_URL` değerini `http://127.0.0.1:8080/` yapın, manifest'e `android:usesCleartextTraffic="true"` ekleyin ve `adb reverse tcp:8080 tcp:8080` çalıştırın. (Android 17, emülatörün `10.0.2.2` adresini yerel ağ koruması nedeniyle engeller.)

### 4. (İsteğe bağlı) Demo botu
Tek cihazla deneme yapmak için, gelen mesajları çözüp şifreli cevap veren bot:
```bash
cd server
go run ./cmd/bot -name "Demo Bot"
```
Uygulamada "Demo Bot" diye arayıp mesaj gönderin. Bot kimliğini `bot-state.json` dosyasında saklar; tekrar çalıştırıldığında aynı kullanıcı olarak devam eder ve bağlantı koparsa kendiliğinden yeniden bağlanır.

## Sunucuya (VPS) Kurulum

`deploy/docker-compose.yml` dört servisi birlikte çalıştırır: **Caddy** (HTTPS), **API**, **PostgreSQL** ve **demo bot**. Dışarıya yalnızca Caddy açıktır (80/443); veritabanı ve API sadece Docker'ın iç ağında erişilebilirdir.

Domain olmadığı için [sslip.io](https://sslip.io) kullanılır: `195-201-220-222.sslip.io` adı kendiliğinden `195.201.220.222` IP'sine çözülür, Caddy de bu ad için Let's Encrypt'ten ücretsiz sertifika alır.

```bash
# Ubuntu sunucuda
apt install -y docker.io docker-compose-v2 git
git clone https://github.com/keremincii/messagingapp.git /opt/messagingapp
cd /opt/messagingapp/deploy
echo "POSTGRES_PASSWORD=$(openssl rand -hex 24)" > .env
echo "DOMAIN=<ip-tireli>.sslip.io" >> .env
docker compose up -d --build
```

Güncelleme: `git pull && docker compose up -d --build`

`server/migrations` klasöründeki dosyalar yalnızca veritabanı ilk kurulurken kendiliğinden çalışır. Var olan bir kurulumu güncellerken yeni dosyaları elle uygulayın:
```bash
docker compose exec -T db psql -U chat -v ON_ERROR_STOP=1 -1 -f - < ../server/migrations/<dosya>.sql
```

## API

| Metot | Yol | Açıklama |
|---|---|---|
| `POST` | `/register` | İsim + public key ile kayıt; `id` ve `token` döner |
| `GET` | `/me` | Kendi profilim |
| `PUT` | `/me` | Durum yazısını ve profil fotoğrafını değiştirme |
| `GET` | `/users/{id}` | Kullanıcı bilgisi, public key, çevrimiçi durumu |
| `GET` | `/users?q=` | İsimle arama |
| `GET` | `/chats` | Sohbet listesi (son mesaj + okunmamış sayısı) |
| `POST` | `/messages` | Şifreli mesaj gönderme |
| `GET` | `/messages?with=&after=` | İki kişi arasındaki mesaj geçmişi |
| `DELETE` | `/messages/{id}` | Kendi mesajını herkesten silme |
| `POST` | `/stories` | Hikaye paylaşma (kişi başına şifreli anahtarlarla) |
| `GET` | `/stories` | Son 24 saatteki hikayeler |
| `DELETE` | `/stories/{id}` | Kendi hikayesini silme |
| `POST` | `/attachments` | Dosya (fotoğraf, ses) yükleme, en fazla 5 MB |
| `GET` | `/attachments/{id}` | Dosyayı indirme |
| `GET` | `/ws` | WebSocket: `message`, `update`, `read`, `presence`, `typing`, `story` olayları |

`/register` ve `/health` dışındaki tüm uçlar `Authorization: Bearer <token>` başlığı ister.

## Güvenlik Notları

- Sunucu token'ları yalnızca SHA-256 özetleriyle saklar. Veritabanı sızsa bile token'lar ele geçirilemez.
- Telefon ile sunucu arasındaki trafik HTTPS/WSS (TLS) ile korunur; mesaj ve fotoğraf içerikleri ayrıca uçtan uca şifrelidir.
- Tüm SQL sorguları parametrelidir (SQL injection'a karşı).
- Kullanıcılar yalnızca dahil oldukları sohbetleri okuyabilir; yetki, URL'den değil token'dan belirlenir.
- **Kısıt:** Uygulama silinirse gizli anahtar da silinir ve eski mesajlar okunamaz. Hesap tek cihaza bağlıdır.
