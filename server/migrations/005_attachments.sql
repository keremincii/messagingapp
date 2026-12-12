-- Şifreli ekler (fotoğraflar). Sunucu içeriği göremez: telefon dosyayı
-- rastgele bir AES anahtarıyla şifreleyip yükler, anahtar mesajın içinde
-- (o da uçtan uca şifreli) karşı tarafa gider.
CREATE TABLE attachments (
    id         BIGSERIAL PRIMARY KEY,
    owner_id   BIGINT NOT NULL REFERENCES users(id),
    data       BYTEA  NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
