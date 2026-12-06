CREATE TABLE messages (
    id                BIGSERIAL PRIMARY KEY,
    sender_id         BIGINT      NOT NULL REFERENCES users(id),
    receiver_id       BIGINT      NOT NULL REFERENCES users(id),
    body_for_receiver BYTEA       NOT NULL,
    body_for_sender   BYTEA       NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at           TIMESTAMPTZ
);

CREATE INDEX messages_pair_idx ON messages (sender_id, receiver_id, id);
