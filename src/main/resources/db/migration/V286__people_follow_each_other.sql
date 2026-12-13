SET LOCAL lock_timeout = '5s';

-- V286__people_follow_each_other.sql
--
-- Athletes follow each other (13/12, Luca: «follower diretti con ricambio»; found by a shared link or by searching a
-- user name, and every follower sees the workouts). docs/DECISIONI.md 2026-12-13 (6). Step 1 of the plan: who follows
-- whom, and nothing of the workouts yet.
--
-- users.handle is the optional user name others search for: lowercase letters, digits, dot and underscore, 3 to 24
-- (TextLimits.HANDLE), unique. Not needed to follow anybody. users.profile_code is the opaque code in the shared link
-- (/persone/p/{code}): every account has one, so a link works without a user name, and nobody learns an internal id.
--
-- follows: user_id follows followed_id, without asking. follow_blocks: user_id blocked blocked_id, who then cannot find,
-- open or follow them; blocking removes the follows in both directions (FollowRepository.block).
--
-- Chi cancella da qui: è la storia dell'atleta e resta finché resta l'account. Le due tabelle cadono con l'uno o con
-- l'altro account (ON DELETE CASCADE dai due lati); il reset le tiene, come il profilo (AccountResetTest).
--
-- Niente dati personali in questa migrazione: due colonne, un codice a caso per account, due tabelle vuote.

ALTER TABLE users
    ADD COLUMN handle VARCHAR(24),
    ADD COLUMN profile_code VARCHAR(12) NOT NULL DEFAULT substr(md5(gen_random_uuid()::text), 1, 12),
    ADD CONSTRAINT chk_users_handle CHECK (handle IS NULL OR handle ~ '^[a-z0-9._]{3,24}$');

CREATE UNIQUE INDEX uq_users_handle ON users (handle) WHERE handle IS NOT NULL;
CREATE UNIQUE INDEX uq_users_profile_code ON users (profile_code);

CREATE TABLE follows (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    followed_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, followed_id),
    CONSTRAINT chk_follows_not_self CHECK (user_id <> followed_id)
);
CREATE INDEX idx_follows_followed ON follows (followed_id, created_at DESC);
CREATE TRIGGER trg_follows_updated_at BEFORE UPDATE ON follows
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE follow_blocks (
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, blocked_id),
    CONSTRAINT chk_follow_blocks_not_self CHECK (user_id <> blocked_id)
);
CREATE INDEX idx_follow_blocks_blocked ON follow_blocks (blocked_id);
CREATE TRIGGER trg_follow_blocks_updated_at BEFORE UPDATE ON follow_blocks
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
