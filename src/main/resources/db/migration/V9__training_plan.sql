-- V9__training_plan.sql
-- The gym routine: a plan, its days, and the exercises in each day.
--
-- WHY THIS IS NOT AN ACTIVITY. Everything in `activities` is something that happened and was
-- measured. A routine is the opposite: it is what the athlete intends to do, it has no date, no
-- heart rate and no duration, and it does not belong in the training load. Forcing it into that
-- table would have meant a column saying "this one is not real", and every query in the
-- application would have had to remember it.
--
-- ONE PLAN PER ATHLETE, deliberately. A plan holds as many days as anyone needs -- push/pull/legs
-- is three days of one plan, not three plans -- and the case that genuinely needs two (a summer
-- block and a winter block kept side by side) can wait until somebody asks for it. The unique
-- constraint below is what makes that a decision rather than an accident.
--
-- REPS IS TEXT, NOT A NUMBER. Real schedules say "8-10", "max", "30s per side". Storing an integer
-- would force the athlete to round their coach's instruction into something it did not say, and
-- nothing here ever does arithmetic on it.

CREATE TABLE training_plans (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name        VARCHAR(120) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_training_plan_user UNIQUE (user_id)
);

CREATE TABLE training_plan_days (
    id        UUID PRIMARY KEY,
    plan_id   UUID NOT NULL REFERENCES training_plans(id) ON DELETE CASCADE,
    -- Explicit rather than relying on insertion order: a day added later can still belong in the
    -- middle, and a list whose order depends on the database is a list that reshuffles itself.
    position  SMALLINT NOT NULL,
    name      VARCHAR(80) NOT NULL
);

CREATE TABLE training_plan_exercises (
    id            UUID PRIMARY KEY,
    day_id        UUID NOT NULL REFERENCES training_plan_days(id) ON DELETE CASCADE,
    position      SMALLINT NOT NULL,
    name          VARCHAR(120) NOT NULL,
    sets          SMALLINT,
    reps          VARCHAR(20),
    rest_seconds  SMALLINT,
    notes         VARCHAR(300),

    CONSTRAINT chk_plan_exercise_sets CHECK (sets IS NULL OR sets BETWEEN 1 AND 50),
    CONSTRAINT chk_plan_exercise_rest CHECK (rest_seconds IS NULL OR rest_seconds BETWEEN 0 AND 3600)
);

-- Both children are always read through their parent, in order.
CREATE INDEX idx_plan_days_plan ON training_plan_days (plan_id, position);
CREATE INDEX idx_plan_exercises_day ON training_plan_exercises (day_id, position);
