CREATE TABLE users (
    id           BIGSERIAL PRIMARY KEY,
    display_name TEXT        NOT NULL,
    public_key   BYTEA       NOT NULL,
    token_hash   BYTEA       NOT NULL UNIQUE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
