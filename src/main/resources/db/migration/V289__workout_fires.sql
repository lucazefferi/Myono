SET LOCAL lock_timeout = '5s';

-- V289__workout_fires.sql
--
-- The flames on a followed athlete's workout (14/12, Luca: «le fiammelle tipo like, tu e altri 11»): a tap gives one,
-- a second tap takes it back, and the owner sees who gave them. No comments: those would need moderation.
-- docs/DECISIONI.md 2026-12-14 (1). Step 4 of the follow plan, DA-FARE §124.
--
-- workout_fires: user_id gave a flame to activity_id, which owner_id did. The owner is written with the flame (from the
-- activity, in the same INSERT) so «Notifiche» and the count on the top bar's flame read the flames received from an
-- index, never through every workout the athlete ever did. Only a follower of the owner can give one, and only to a workout
-- the owner did (WorkoutFireRepository.give checks both in the INSERT).
--
-- Chi cancella da qui: un allenamento cancellato porta via le sue fiammelle (ON DELETE CASCADE dall'attività, anche dal
-- reset di chi l'ha fatto), un account cancellato porta via quelle che ha dato. Il reset di chi le ha date le tiene, come
-- chi segue (AccountResetTest).
--
-- users.notices_seen_at: when the athlete last opened «Notifiche» (14/12, Luca: «le notifiche ... in alto a dx [...] icona
-- fiammella, che racchiude le notifiche»). The flames and the follows after it are the new ones, on the flame in the top
-- bar. Null until the page is first opened. It goes with the account.
--
-- Niente dati personali in questa migrazione: una tabella vuota e una colonna vuota.

CREATE TABLE workout_fires (
    activity_id UUID        NOT NULL REFERENCES activities (id) ON DELETE CASCADE,
    owner_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (activity_id, user_id)
);
CREATE INDEX idx_workout_fires_user ON workout_fires (user_id);
CREATE INDEX idx_workout_fires_owner ON workout_fires (owner_id, created_at DESC);
CREATE TRIGGER trg_workout_fires_updated_at BEFORE UPDATE ON workout_fires
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE users ADD COLUMN notices_seen_at TIMESTAMPTZ;
