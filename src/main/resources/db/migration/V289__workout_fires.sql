SET LOCAL lock_timeout = '5s';

-- V289__workout_fires.sql
--
-- The flames on a followed athlete's workout (14/12, Luca: «le fiammelle tipo like, tu e altri 11»): a tap gives one,
-- a second tap takes it back, and the owner sees who gave them. No comments: those would need moderation.
-- docs/DECISIONI.md 2026-12-14 (1). Step 4 of the follow plan, DA-FARE §124.
--
-- workout_fires: user_id gave a flame to activity_id. Only a follower of the owner can give one, and only to a workout
-- the owner did (WorkoutFireRepository.give checks both in the INSERT).
--
-- Chi cancella da qui: un allenamento cancellato porta via le sue fiammelle (ON DELETE CASCADE dall'attività, anche dal
-- reset di chi l'ha fatto), un account cancellato porta via quelle che ha dato. Il reset di chi le ha date le tiene, come
-- chi segue (AccountResetTest).
--
-- Niente dati personali in questa migrazione: una tabella vuota.

CREATE TABLE workout_fires (
    activity_id UUID        NOT NULL REFERENCES activities (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (activity_id, user_id)
);
CREATE INDEX idx_workout_fires_user ON workout_fires (user_id);
CREATE TRIGGER trg_workout_fires_updated_at BEFORE UPDATE ON workout_fires
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
