-- V42__weight_log.sql
-- The athlete's weight, over time.
--
-- users.weight_kg has been a single number since the first migration: what they weigh now. That is
-- the number every formula needs - the calorie targets, the energy estimates, the load figures - and
-- it is the wrong shape for the question actually being asked. "Peso e ricomposizione" was on
-- Davide's list, and when asked which half he meant he chose the tracking: whether the number is
-- moving, in which direction and how fast. One column cannot answer that, and overwriting it every
-- time somebody weighs themselves is how the answer was being thrown away.
--
-- ONE ROW PER DAY, and the primary key says so. Weighing yourself twice before breakfast is one
-- fact about one morning, not two data points, and a chart of the second reading is a chart of when
-- somebody stepped on the scales twice. The service upserts on (user_id, weighed_on), so the last
-- reading of a day wins - which is also what an athlete correcting a typo expects.
--
-- A LOCAL DAY, like planned_sessions and for the same reason: a weight belongs to the morning it was
-- taken in the athlete's own calendar. A timestamptz would move a Sunday weigh-in into Saturday or
-- Monday depending on where the row is read.
--
-- users.weight_kg IS NOT REPLACED BY THIS. Recording a weight writes both: the row here, so the
-- history exists, and the profile column, so every formula that already reads it stays correct
-- without knowing this table exists. Two writes rather than a join in a dozen places, and the
-- profile column keeps its meaning - "what they weigh now" - rather than becoming a cache of a
-- query that could be stale.

CREATE TABLE weight_entries (
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    weighed_on DATE NOT NULL,

    -- The same precision and the same bounds as users.weight_kg, so a figure that could be stored
    -- in one cannot be refused by the other. The range is the service's rule as well; this is what
    -- holds if anything ever writes here without going through it.
    weight_kg  NUMERIC(5,2) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (user_id, weighed_on),
    CONSTRAINT chk_weight_entry_range CHECK (weight_kg BETWEEN 25 AND 400)
);

-- Every read is "this athlete's weights, newest first", for a chart of the last months and for the
-- one figure the coach is given. The primary key already covers (user_id, weighed_on) ascending;
-- this is the same columns in the order the reads actually want.
CREATE INDEX idx_weight_entries_user_day ON weight_entries (user_id, weighed_on DESC);

-- What is already known, so the chart is not empty on the day this ships. Every athlete who has a
-- weight in their profile gets one entry dated the day they last touched the profile: it is the
-- only date this application can honestly attach to that number. ON CONFLICT DO NOTHING because a
-- re-run of a migration must not overwrite a real weigh-in.
INSERT INTO weight_entries (user_id, weighed_on, weight_kg)
SELECT id, (updated_at AT TIME ZONE COALESCE(time_zone, 'UTC'))::date, weight_kg
FROM users
WHERE weight_kg IS NOT NULL AND weight_kg BETWEEN 25 AND 400
ON CONFLICT DO NOTHING;
