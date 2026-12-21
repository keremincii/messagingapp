-- Profil: durum yazısı ve profil fotoğrafı (fotoğraf attachments tablosunda durur).
ALTER TABLE users ADD COLUMN status    TEXT NOT NULL DEFAULT '';
ALTER TABLE users ADD COLUMN avatar_id BIGINT REFERENCES attachments(id);
