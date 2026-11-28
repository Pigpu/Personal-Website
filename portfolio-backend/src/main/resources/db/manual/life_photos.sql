-- Manual production migration for Life Photo Wall (idempotent)
CREATE TABLE IF NOT EXISTS life_photos (
    id BIGSERIAL PRIMARY KEY,
    image_url VARCHAR(2000) NOT NULL,
    thumb_url VARCHAR(2000) NOT NULL,
    cos_key VARCHAR(500) NOT NULL DEFAULT '',
    thumb_cos_key VARCHAR(500) NOT NULL DEFAULT '',
    caption VARCHAR(500) NOT NULL DEFAULT '',
    location VARCHAR(120) NOT NULL DEFAULT '',
    tag VARCHAR(60) NOT NULL DEFAULT '',
    taken_date DATE,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    width INTEGER,
    height INTEGER,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_life_photos_order
    ON life_photos (pinned DESC, taken_date DESC, created_at DESC, id DESC);
