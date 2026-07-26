-- V4__user_theme_preference.sql
-- Per-user colour theme (dark or light).
--
-- The dark theme is the brand, but it is close to unreadable outdoors in direct
-- sunlight - which is exactly where an endurance athlete checks a session. The
-- light theme is an accessibility fix, not a decoration.
--
-- Stored on the account, next to the language preference and for the same
-- reason: the choice should follow the athlete to their phone, not live in one
-- browser's cookie jar.
--
-- Additive, with a default matching today's behaviour, so existing rows need no
-- backfill and the migration cannot fail on data.

ALTER TABLE users
    ADD COLUMN preferred_theme VARCHAR(8) NOT NULL DEFAULT 'dark';

ALTER TABLE users
    ADD CONSTRAINT chk_users_preferred_theme CHECK (preferred_theme IN ('dark', 'light'));
