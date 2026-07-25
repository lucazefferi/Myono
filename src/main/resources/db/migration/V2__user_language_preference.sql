-- V2__user_language_preference.sql
-- Per-user UI language (English or Italian).
--
-- Stored on the account rather than only in a cookie so the choice follows the
-- athlete across devices and browsers. Applied right after login; before that,
-- anonymous pages use the language picked on the login screen.
--
-- Additive migration with a default, so it applies to existing rows without a
-- rewrite and needs no backfill step.

ALTER TABLE users
    ADD COLUMN preferred_language VARCHAR(5) NOT NULL DEFAULT 'en';

ALTER TABLE users
    ADD CONSTRAINT chk_users_preferred_language CHECK (preferred_language IN ('en', 'it'));
