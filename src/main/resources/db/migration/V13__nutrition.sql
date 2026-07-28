-- V13__nutrition.sql
-- What the athlete ate and drank today.
--
-- ONE ROW PER THING LOGGED, not one row per day with running totals. A day's total is a sum over
-- rows, which means a mistyped meal is one row to delete rather than arithmetic to undo, and the
-- athlete can see what the number is made of. The read this serves is always "one athlete, one
-- day", which is exactly what the index below covers.
--
-- NO TARGETS TABLE, and no target columns on users. Every target this feature shows is derived
-- from the profile that already exists - weight, height, age - by NutritionTargets. A stored target
-- would be a second copy of something computed from data the athlete can change on the profile at
-- any moment, and the two would disagree the first time they changed their weight. Deriving also
-- means the feature works the day it ships, with nothing to fill in first.
--
-- MACROS ARE NULLABLE because an estimate can be partial. "Two glasses of water" has hydration and
-- nothing else; "a handful of almonds" read off a photograph may come back with kcal and fat and no
-- honest number for the rest. A null says "not known", which a zero would misreport as "none" and
-- then quietly drag every average down - the same mistake V1 avoids for a missing power reading.
--
-- DESCRIPTION IS WHAT THE ATHLETE TYPED, or what the model read off the photo. Kept because the
-- numbers alone are unreviewable: "620 kcal" tells you nothing about whether the estimate was
-- sensible, and "150g pollo, 60g orzo" tells you immediately.
--
-- THE PHOTOGRAPH IS NOT HERE. Deliberately, and for the same reason as the schedule scan: the
-- image is read once on the request that carries it and never stored. There is no column for it,
-- no file on disk, and so nothing to delete afterwards.

CREATE TABLE nutrition_entries (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- A date, not a timestamp: the question is always "what did I eat today", and a meal at 00:30
    -- belongs to the day the athlete says it does. Filled by the server from the athlete's request,
    -- so a stale page cannot backdate anything.
    logged_on    DATE NOT NULL DEFAULT current_date,
    description  VARCHAR(300) NOT NULL,
    kcal         INTEGER,
    carbs_g      NUMERIC(6, 1),
    protein_g    NUMERIC(6, 1),
    fat_g        NUMERIC(6, 1),
    water_ml     INTEGER,
    -- Whether the numbers came from a photograph, from typed text, or straight from the athlete.
    -- Shown on the row, because an estimate read off a picture deserves more scepticism than one
    -- the athlete typed off a packet.
    source       VARCHAR(12) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- Ceilings, not opinions. These exist so a misread photograph or a bad estimate cannot store a
    -- number that makes every total meaningless: nobody eats 20,000 kcal in one sitting, and a
    -- value that large is a bug, not a meal.
    CONSTRAINT chk_nutrition_kcal CHECK (kcal IS NULL OR kcal BETWEEN 0 AND 10000),
    CONSTRAINT chk_nutrition_carbs CHECK (carbs_g IS NULL OR carbs_g BETWEEN 0 AND 2000),
    CONSTRAINT chk_nutrition_protein CHECK (protein_g IS NULL OR protein_g BETWEEN 0 AND 2000),
    CONSTRAINT chk_nutrition_fat CHECK (fat_g IS NULL OR fat_g BETWEEN 0 AND 2000),
    CONSTRAINT chk_nutrition_water CHECK (water_ml IS NULL OR water_ml BETWEEN 0 AND 20000),
    CONSTRAINT chk_nutrition_source CHECK (source IN ('TEXT', 'PHOTO', 'MANUAL'))
);

-- The only read this table serves: one athlete, one day, newest first.
CREATE INDEX idx_nutrition_user_day ON nutrition_entries (user_id, logged_on DESC, created_at DESC);
