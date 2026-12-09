SET LOCAL lock_timeout = '5s';

-- Which set of phone readings the athlete saw when choosing their consents: 1 up to 09/12 (steps, calories, sleep,
-- workouts), 2 with resting heart rate and HRV (V278). An athlete past the setup with a number below
-- UserAccount.PHONE_READS_NOW gets the Home pop-up that stays until «Fatto» on «I tuoi consensi».
-- Whoever chose after the heart release went live (v1.25.83, previous deploy removed at 16:38:24 UTC) starts at 2.
-- Deleted with the account; no personal data.
ALTER TABLE users ADD COLUMN phone_reads_seen SMALLINT NOT NULL DEFAULT 0
    CONSTRAINT users_phone_reads_seen_check CHECK (phone_reads_seen >= 0);

UPDATE users SET phone_reads_seen = 2 WHERE phone_reads_chosen_at >= TIMESTAMPTZ '2026-12-09 16:38:30+00';
