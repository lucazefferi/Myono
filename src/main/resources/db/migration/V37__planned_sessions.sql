-- V37__planned_sessions.sql
-- A session the athlete intends to do, on a day.
--
-- The application could say what happened and what a week still owes in total; it could not say
-- "Thursday, easy 8 km". Every card that wanted to talk about the future had to infer it from a
-- weekly target, and the coach was explicitly forbidden from naming a day for exactly that reason -
-- a sentence about "your session at six" built out of a weekly subtraction is the coach telling the
-- athlete something nobody ever told it. This table is what makes naming the day honest.
--
-- NOT AN ACTIVITY, and not a training_plan either. `activities` holds sessions that happened and
-- were measured; `training_plans` holds a gym routine with no date at all - "Push Day", done
-- whenever. This is the third thing: dated intent. It can point at a routine (Thursday, that gym
-- schedule) without being one.
--
-- A LOCAL DAY, NOT AN INSTANT. planned_on is a DATE and planned_at an optional TIME, both in the
-- athlete's own calendar, and that is deliberate: a plan for Thursday is Thursday wherever the
-- athlete happens to be, whereas a timestamptz would be an instant that lands on Wednesday or
-- Friday depending on the zone the row is read in. It is the opposite of an activity, where the
-- instant is the fact and the calendar day is derived from it.
--
-- THE TIME IS OPTIONAL because "Thursday, long run" is how people plan. A NOT NULL time would force
-- a default hour into the row, and the athlete would then be shown - and the coach would then quote
-- - a time nobody chose.

CREATE TABLE planned_sessions (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    sport_type   VARCHAR(30) NOT NULL,
    planned_on   DATE NOT NULL,
    planned_at   TIME,

    -- What the session is meant to be. Both optional, and at most one is the point of any given
    -- session: kilometres for a run, minutes for an hour on the bike or in the gym. A plan with
    -- neither is still a plan - "Thursday, legs" is a useful thing to write down.
    distance_km  NUMERIC(5,1),
    duration_min SMALLINT,

    -- The gym routine to follow, when the session is one. ON DELETE SET NULL, not CASCADE: deleting
    -- a routine should not silently remove Thursday from the athlete's week.
    plan_id      UUID REFERENCES training_plans(id) ON DELETE SET NULL,

    note         VARCHAR(300),

    -- PLANNED until it is done or deliberately dropped. SKIPPED exists rather than deleting the row
    -- because a skipped session is information: a coach reading three skipped strength sessions
    -- knows something a coach reading an empty week does not.
    status       VARCHAR(16) NOT NULL DEFAULT 'PLANNED',

    -- The workout that fulfilled it, when one has. Set by matching an arriving activity to the day
    -- and the discipline, so the athlete never has to tick anything off by hand.
    done_activity_id UUID REFERENCES activities(id) ON DELETE SET NULL,

    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_planned_status CHECK (status IN ('PLANNED', 'DONE', 'SKIPPED')),
    -- Bounds in the database as well as in the service. The service is where the athlete gets a
    -- readable message; this is what holds if anything ever writes here without going through it.
    CONSTRAINT chk_planned_distance CHECK (distance_km IS NULL OR distance_km BETWEEN 0.1 AND 500),
    CONSTRAINT chk_planned_duration CHECK (duration_min IS NULL OR duration_min BETWEEN 5 AND 600)
);

-- Every read is "this athlete's sessions, in day order": the week ahead, the next one, and the
-- match for an activity that just landed.
CREATE INDEX idx_planned_sessions_user_day ON planned_sessions (user_id, planned_on);
