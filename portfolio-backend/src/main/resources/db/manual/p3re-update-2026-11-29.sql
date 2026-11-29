-- ============================================================================
-- Personal Website P3R Redesign — Combined Production PostgreSQL Migration
-- Covers all database schema changes made on 2026-11-28 ~ 2026-11-29:
--   1. Homepage welcome overlay fields (homepage_translations)
--   2. Life Photo Wall table & index (life_photos)
--   3. User Center COS avatar column (users.avatar_url)
--   4. Guestbook "I Was Here" atomic counter & message wall
--      (guestbook_counter, guestbook_messages)
--
-- Safe & idempotent: additive only, preserves all existing production data,
-- and can be executed multiple times safely inside a single transaction.
-- ============================================================================

BEGIN;

-- 1. 首页开场欢迎语自定义字段（中/英/日三语）
ALTER TABLE homepage_translations
    ADD COLUMN IF NOT EXISTS welcome_title VARCHAR(200) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS welcome_subtitle VARCHAR(500) NOT NULL DEFAULT '';

-- 2. 生活记录 · 照片墙表与排序索引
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

-- 3. 用户中心 · COS 头像地址字段（文章评论与留言板同步联表读取）
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS avatar_url VARCHAR(500);

-- 4. 留言板 · 「到此一游」单行全局计数器与 100 字留言墙
CREATE TABLE IF NOT EXISTS guestbook_counter (
    id BIGINT PRIMARY KEY CONSTRAINT guestbook_counter_singleton CHECK (id = 1),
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

COMMIT;

-- ============================================================================
-- Optional verification queries (run after COMMIT to confirm schema state):
-- SELECT column_name, data_type FROM information_schema.columns
--   WHERE table_name IN ('homepage_translations', 'users')
--     AND column_name IN ('welcome_title', 'welcome_subtitle', 'avatar_url');
-- SELECT table_name FROM information_schema.tables
--   WHERE table_name IN ('life_photos', 'guestbook_counter', 'guestbook_messages');
-- ============================================================================
