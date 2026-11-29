-- Add avatar_url column to users table for COS-hosted user avatars.
-- Safe to run multiple times (idempotent).
ALTER TABLE users ADD COLUMN IF NOT EXISTS avatar_url VARCHAR(500);
