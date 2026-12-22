-- Herkesten silinen mesaj: satır kalır, şifreli içeriği boşaltılır.
ALTER TABLE messages ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT false;

-- Hikaye: 24 saat görünen şifreli fotoğraf (fotoğraf attachments tablosunda).
CREATE TABLE stories (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT      NOT NULL REFERENCES users(id),
    attachment_id BIGINT      NOT NULL REFERENCES attachments(id) ON DELETE CASCADE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Fotoğrafın anahtarı, görebilecek her kişi için ayrı şifrelenir.
CREATE TABLE story_keys (
    story_id BIGINT NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    user_id  BIGINT NOT NULL REFERENCES users(id),
    body     BYTEA  NOT NULL,
    PRIMARY KEY (story_id, user_id)
);
CREATE INDEX story_keys_user_idx ON story_keys (user_id);
