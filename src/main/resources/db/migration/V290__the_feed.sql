SET LOCAL lock_timeout = '5s';
-- The index is built on the whole table of workouts: more than the thirty seconds of every statement.
SET LOCAL statement_timeout = '10min';

-- V290__the_feed.sql
--
-- The feed on the home (14/12, Luca: «Feed mostra tutti gli allenamenti caricati di default con selettore "tutti" e si può
-- spostare su "seguiti"», and «tutti senza chiedere e opzione "nascondi i miei allenamenti a chi non mi segue"»).
-- docs/DECISIONI.md 2026-12-14 (5).
--
-- users.workouts_hidden: the athlete keeps their workouts out of «Tutti» for whoever does not follow them, and out of
-- their profile for the same people. Off by default, as Luca chose. It goes with the account, like every column of users.
--
-- idx_activities_start_time: the feed reads the last fourteen days of every athlete, newest first. The only index on the
-- time was (user_id, start_time), which serves one athlete; without this one the read is a scan of the whole table.
--
-- Niente dati personali in questa migrazione: una colonna spenta e un indice.

ALTER TABLE users ADD COLUMN workouts_hidden BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS idx_activities_start_time ON activities (start_time DESC, id DESC);
