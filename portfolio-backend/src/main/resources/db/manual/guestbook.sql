-- Guestbook check-in counter (single row id = 1) and message wall.
-- Safe to run multiple times (idempotent).
CREATE TABLE IF NOT EXISTS guestbook_counter (
    id BIGINT PRIMARY KEY CHECK (id = 1),
    check_in_count BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO guestbook_counter (id, check_in_count)
VALUES (1, 0)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS guestbook_messages (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    content VARCHAR(300) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_guestbook_messages_created
    ON guestbook_messages (created_at DESC, id DESC);
