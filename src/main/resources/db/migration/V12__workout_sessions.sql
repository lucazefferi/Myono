-- V12__workout_sessions.sql
-- Splits "the schedule" from "what actually happened in the gym today".
--
-- V11 put the tick on the template, and called that a compromise worth naming: real per-session
-- history was a bigger feature, worth doing later rather than badly now. This is that feature.
--
-- COMPLETED LEAVES THE TEMPLATE. A plan is now purely what the athlete intends to do; nothing
-- about running it lives on training_plan_sets any more.
--
-- "EXECUTE" COPIES, IT DOES NOT LINK. Starting a workout snapshots every planned rep, weight and
-- rest onto a log row of its own, alongside the athlete's actual numbers for that set. Two
-- consequences fall out of that:
--   - A plan edited or deleted next week does not rewrite last Tuesday's history. The foreign keys
--     back to the template are kept, but as SET NULL: useful while they resolve, harmless once
--     they do not.
--   - "Deviated" is just a comparison between two columns on the same row (planned vs actual), not
--     a join back to a template that may have already changed shape.
--
-- ONE AGGREGATE, as training_plans already is: workout_sessions -> workout_exercise_notes ->
-- workout_set_logs. The exercise-notes row is not an afterthought bolted beside the sets; it is
-- their parent, because a session's sets are always read grouped by exercise, and grouping them by
-- a foreign key nobody joins through would just be the same tree with extra steps.
--
-- AI_CALLS is unrelated to the workout tables above except in motive: AiBudgetGuard's daily cap was
-- counted from chat messages, so a feature that calls the same model without writing a ChatMessage
-- - exactly what the AI feedback in this migration's feature does - spent budget nobody metered.
-- One shared ledger, one column naming which feature spent it, fixes that for every caller at once
-- rather than just this one.

CREATE TABLE ai_calls (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    feature     VARCHAR(30) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The only read this table serves: how many calls has this athlete made recently, across every
-- feature that spends budget.
CREATE INDEX idx_ai_calls_user ON ai_calls (user_id, created_at);

ALTER TABLE training_plan_sets DROP COLUMN completed;

CREATE TABLE workout_sessions (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- SET NULL, not CASCADE: deleting the template must not erase the record of having trained.
    plan_id      UUID REFERENCES training_plans(id) ON DELETE SET NULL,
    -- The plan's name at the moment "Esegui" was pressed. The plan can be renamed or removed
    -- afterwards; the session still says what the athlete was following that day.
    plan_name    VARCHAR(120) NOT NULL,
    started_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- NULL while the workout is still open on the athlete's phone.
    finished_at  TIMESTAMPTZ,
    notes        VARCHAR(2000),
    -- The coach's analysis of the whole session, generated once at "Termina Allenamento" and kept
    -- rather than regenerated on every later visit to the page - regenerating it would be another
    -- billed call for a page that is now just being read.
    ai_summary   TEXT
);

CREATE INDEX idx_workout_sessions_user ON workout_sessions (user_id, started_at DESC);

CREATE TABLE workout_exercise_notes (
    id                UUID PRIMARY KEY,
    session_id        UUID NOT NULL REFERENCES workout_sessions(id) ON DELETE CASCADE,
    plan_exercise_id  UUID REFERENCES training_plan_exercises(id) ON DELETE SET NULL,
    position          SMALLINT NOT NULL,
    -- Snapshotted for the same reason plan_name is: the exercise can be renamed or removed from
    -- the template later without corrupting what this session says was actually done.
    exercise_name     VARCHAR(120) NOT NULL,
    note              VARCHAR(500),
    ai_feedback       TEXT
);

CREATE INDEX idx_workout_exercise_notes_session ON workout_exercise_notes (session_id, position);

CREATE TABLE workout_set_logs (
    id                     UUID PRIMARY KEY,
    exercise_note_id       UUID NOT NULL REFERENCES workout_exercise_notes(id) ON DELETE CASCADE,
    position               SMALLINT NOT NULL,
    -- What the template said, copied in at "Esegui" and never changed again.
    planned_reps           VARCHAR(20),
    planned_weight_kg      NUMERIC(6, 2),
    planned_rest_seconds   SMALLINT,
    -- What the athlete actually did. Starts equal to the planned columns and diverges from there;
    -- "deviated" is simply these not matching those any more.
    reps                   VARCHAR(20),
    weight_kg              NUMERIC(6, 2),
    rest_seconds           SMALLINT,
    completed              BOOLEAN NOT NULL DEFAULT FALSE,

    CONSTRAINT chk_workout_set_log_planned_weight
        CHECK (planned_weight_kg IS NULL OR planned_weight_kg BETWEEN 0 AND 1000),
    CONSTRAINT chk_workout_set_log_weight CHECK (weight_kg IS NULL OR weight_kg BETWEEN 0 AND 1000),
    CONSTRAINT chk_workout_set_log_planned_rest
        CHECK (planned_rest_seconds IS NULL OR planned_rest_seconds BETWEEN 0 AND 3600),
    CONSTRAINT chk_workout_set_log_rest CHECK (rest_seconds IS NULL OR rest_seconds BETWEEN 0 AND 3600)
);

CREATE INDEX idx_workout_set_logs_exercise ON workout_set_logs (exercise_note_id, position);
