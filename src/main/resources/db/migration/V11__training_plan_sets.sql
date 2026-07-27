-- V11__training_plan_sets.sql
-- Reshapes the gym routine into what a schedule actually looks like:
--
--     scheda ("Push Day")  ->  exercises  ->  sets
--
-- V9 shipped two things this corrects, both of them guesses that turned out wrong once the shape
-- was described properly.
--
-- ONE PLAN PER ATHLETE BECOMES MANY. V9 assumed push/pull/legs was three days of one plan. In
-- practice the thing an athlete names, opens and follows is the single session — "Push Day" — and
-- they keep several side by side. So the intermediate "day" level disappears: a plan *is* a day,
-- and the unique constraint on user_id goes with it.
--
-- ONE ROW PER SET. An exercise used to carry one set count, one rep figure and one rest time, which
-- can only describe a routine where every set is identical. Real schedules are not: 8 reps at 10 kg,
-- then 6 at 17, then 4 at 22, with the rest lengthening as the weight climbs. Averaging that into
-- "3 × 6, 90s" throws away the part the athlete is following.
--
-- WEIGHT IS NUMERIC, REPS STAYS TEXT. A weight is arithmetic — compared, progressed, and 17.5 is an
-- ordinary value. Reps are not: "8-10", "max", "30s per side" all appear in real plans, and nothing
-- in the application ever adds them up.
--
-- COMPLETED LIVES ON THE SET, and this is a compromise worth naming. A plan is a template; ticking
-- boxes during a workout is a log. Putting the tick on the template means it is still there next
-- week, which is why a plan has a "clear ticks" action. Real per-session history — every workout
-- kept separately, weights compared over months — is a bigger feature and a different table, and
-- doing it badly now would be worse than doing it later.
--
-- NOTHING IS LOST. Every existing exercise keeps its name and gains sets expanded from the count it
-- used to carry; every day becomes a plan of its own, named as the day was.

-- ---------------------------------------------------------------------------
-- 1. Exercises point at a plan directly, not at a day.
-- ---------------------------------------------------------------------------
ALTER TABLE training_plans DROP CONSTRAINT uq_training_plan_user;
ALTER TABLE training_plan_exercises ADD COLUMN plan_id UUID REFERENCES training_plans(id) ON DELETE CASCADE;

-- A scratch column recording which day each new plan came from. Matching on the name instead
-- would have been ambiguous the moment two days shared one — "Gambe" in two different plans, or a
-- plan already called what a day is called — and an ambiguous join here silently attaches an
-- athlete's exercises to the wrong schedule. The column is dropped at the end of this migration.
ALTER TABLE training_plans ADD COLUMN migrated_from_day UUID;

-- Each day of an existing plan becomes a plan in its own right, keeping the day's name: that is
-- what the athlete typed, and it is the name they will look for.
INSERT INTO training_plans (id, user_id, name, created_at, updated_at, migrated_from_day)
SELECT gen_random_uuid(), p.user_id, d.name, p.created_at, p.updated_at, d.id
FROM training_plan_days d
JOIN training_plans p ON p.id = d.plan_id;

-- Re-home the exercises onto the plan that replaced their day, by id.
UPDATE training_plan_exercises e
SET plan_id = np.id
FROM training_plans np
WHERE np.migrated_from_day = e.day_id;

-- ORDER MATTERS HERE, and getting it wrong destroys data rather than failing.
--
-- day_id has to go *before* the old plans are deleted. Both foreign keys are ON DELETE CASCADE:
-- days point at plans, exercises point at days. Deleting an old plan therefore cascades to its
-- days and from there to the exercises just re-homed above — the migration would have succeeded
-- and quietly emptied every schedule. Dropping the column severs that chain first.
--
-- It also has to go before the table is dropped, for the ordinary reason: a table cannot be
-- dropped while a foreign key still references it.
ALTER TABLE training_plan_exercises DROP COLUMN day_id;

-- Any exercise still without a plan belonged to a day that no longer exists, which cannot happen
-- given the steps above — but a NOT NULL added only after the data is known to be sound is how you
-- find out rather than assume.
DELETE FROM training_plan_exercises WHERE plan_id IS NULL;
ALTER TABLE training_plan_exercises ALTER COLUMN plan_id SET NOT NULL;

-- Now the old plans can go: they have been replaced by the plans made from their days, and nothing
-- of value hangs off them any more.
DELETE FROM training_plans p
WHERE p.migrated_from_day IS NULL
  AND EXISTS (SELECT 1 FROM training_plan_days d WHERE d.plan_id = p.id);

DROP TABLE training_plan_days;
ALTER TABLE training_plans DROP COLUMN migrated_from_day;

-- ---------------------------------------------------------------------------
-- 2. Sets become rows.
-- ---------------------------------------------------------------------------
CREATE TABLE training_plan_sets (
    id            UUID PRIMARY KEY,
    exercise_id   UUID NOT NULL REFERENCES training_plan_exercises(id) ON DELETE CASCADE,
    position      SMALLINT NOT NULL,
    reps          VARCHAR(20),
    weight_kg     NUMERIC(6, 2),
    rest_seconds  SMALLINT,
    completed     BOOLEAN NOT NULL DEFAULT FALSE,

    CONSTRAINT chk_plan_set_weight CHECK (weight_kg IS NULL OR weight_kg BETWEEN 0 AND 1000),
    CONSTRAINT chk_plan_set_rest CHECK (rest_seconds IS NULL OR rest_seconds BETWEEN 0 AND 3600)
);

-- "4 × 8, 90s" becomes four identical sets, which is exactly what it always meant — the old shape
-- simply could not say anything else.
INSERT INTO training_plan_sets (id, exercise_id, position, reps, weight_kg, rest_seconds, completed)
SELECT gen_random_uuid(), e.id, n::smallint, e.reps, NULL, e.rest_seconds, FALSE
FROM training_plan_exercises e
CROSS JOIN LATERAL generate_series(1, GREATEST(COALESCE(e.sets, 1), 1)) AS n;

ALTER TABLE training_plan_exercises DROP COLUMN sets;
ALTER TABLE training_plan_exercises DROP COLUMN reps;
ALTER TABLE training_plan_exercises DROP COLUMN rest_seconds;

-- ---------------------------------------------------------------------------
-- 3. Indexes for the only two reads there are: a plan's exercises, an exercise's sets.
-- ---------------------------------------------------------------------------
DROP INDEX IF EXISTS idx_plan_exercises_day;
CREATE INDEX idx_plan_exercises_plan ON training_plan_exercises (plan_id, position);
CREATE INDEX idx_plan_sets_exercise ON training_plan_sets (exercise_id, position);
-- The dashboard shows an athlete's three most recent plans.
CREATE INDEX idx_training_plans_user ON training_plans (user_id, updated_at DESC);
