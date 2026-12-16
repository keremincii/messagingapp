-- Aynı isimle ikinci kayıt olmasın (büyük/küçük harf fark etmez).
CREATE UNIQUE INDEX users_name_idx ON users (lower(display_name));
