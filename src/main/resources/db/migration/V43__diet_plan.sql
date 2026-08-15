-- V43__diet_plan.sql
-- The written eating plan: meals, dishes and grammages, for one athlete.
--
-- The nutrition monitor counts what has been eaten. It has never said what to eat, and "scheda
-- alimentare" was on Davide's list from the beginning: a plan with real dishes and real weights,
-- coherent with the athlete's weight, sex, height, lifestyle and goals. Counting a day is a
-- different job from planning one, and nothing in this schema could hold the second.
--
-- A DOCUMENT, NOT A TABLE OF MEALS. Everywhere else in this application a structure the athlete
-- edits gets its own rows - training_plans has exercises, exercises have sets - because those are
-- edited one field at a time by forms. This is not edited: it is written once by the coach, read
-- for a fortnight, and replaced by a new one. Storing it as one JSON document keeps it in the shape
-- it was written and read in, and spares the schema four tables that would only ever be written
-- whole and read whole. If the day comes when a meal is edited in place, that is the day for the
-- tables.
--
-- HISTORY RATHER THAN ONE CURRENT ROW. Rewriting a plan costs an AI interaction, so an athlete who
-- asks for a new one and prefers the old one should not have lost it. The page shows the newest and
-- the rest stay; the ceiling below is what keeps that from growing without bound.
--
-- THE TOTALS ARE COLUMNS as well as being inside the document. They are what the card shows without
-- parsing anything, and what a later query would group by. Denormalised deliberately and written
-- once, by the same code that writes the document - there is no second path that could disagree.

CREATE TABLE diet_plans (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    -- The plan itself: meals, each with its dishes and their weights in grams.
    plan_json  TEXT NOT NULL,

    -- What the plan adds up to, as the coach wrote it. Nullable because a plan that could not be
    -- totalled is still a plan worth showing.
    kcal       INTEGER,
    protein_g  SMALLINT,
    carbs_g    SMALLINT,
    fat_g      SMALLINT,

    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_diet_kcal CHECK (kcal IS NULL OR kcal BETWEEN 500 AND 10000)
);

-- The only read there is: this athlete's plans, newest first.
CREATE INDEX idx_diet_plans_user_created ON diet_plans (user_id, created_at DESC);
