-- V38__proposed_week.sql
-- A week of training the coach suggests, before the athlete has agreed to any of it.
--
-- WHY NOT A STATUS ON planned_sessions. That table has one property the whole feature above it
-- rests on: a row in it is something the athlete themselves said they would do. It is what lets the
-- coach name a day at all -- see V37 -- and what makes "you planned three and did none" an honest
-- sentence. Putting machine-written rows in there behind a PROPOSED flag would mean every read in
-- the application had to remember to exclude them, and the first one that forgot would have the
-- coach discussing a session nobody agreed to as though the athlete had committed to it. A separate
-- table cannot be forgotten: nothing that reads plans can see these unless it asks for them.
--
-- ONE PROPOSAL AT A TIME, per athlete, enforced by the unique constraint. Generating a second one
-- replaces the first: two competing weeks on screen is a decision the athlete did not ask to make,
-- and a pile of stale proposals is a table that grows for no reason.
--
-- ACCEPTING COPIES AND DELETES. The proposal is not the plan; it becomes one. After accepting there
-- is no trace here, which is also the answer to "what if they accept half of it" -- the half they
-- kept is now theirs, and the half they dropped was never anything.

CREATE TABLE plan_proposals (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    -- One short paragraph: why this week looks the way it does. Shown above the sessions, because a
    -- list of sessions with no reasoning is something to obey rather than to judge, and the athlete
    -- is the one being asked to agree.
    rationale  VARCHAR(1000),

    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_plan_proposal_user UNIQUE (user_id)
);

-- The same shape as a planned session, deliberately: accepting is a copy, and two shapes that had
-- to be mapped between would be two places for a field to be dropped in translation.
CREATE TABLE plan_proposal_sessions (
    id           UUID PRIMARY KEY,
    proposal_id  UUID NOT NULL REFERENCES plan_proposals(id) ON DELETE CASCADE,

    -- Explicit rather than relying on insertion order, for the same reason the schedule days carry
    -- one: a list whose order depends on the database is a list that reshuffles itself between two
    -- reads of the same proposal.
    position     SMALLINT NOT NULL,

    sport_type   VARCHAR(30) NOT NULL,
    planned_on   DATE NOT NULL,
    planned_at   TIME,
    distance_km  NUMERIC(5,1),
    duration_min SMALLINT,
    note         VARCHAR(300),

    -- The same bounds as planned_sessions. These rows are written from a model's reply, so they are
    -- the ones that most need a floor under them -- the service clamps and drops first, and this is
    -- what holds if anything ever writes here without going through it.
    CONSTRAINT chk_proposal_distance CHECK (distance_km IS NULL OR distance_km BETWEEN 0.1 AND 500),
    CONSTRAINT chk_proposal_duration CHECK (duration_min IS NULL OR duration_min BETWEEN 5 AND 600)
);

CREATE INDEX idx_proposal_sessions ON plan_proposal_sessions (proposal_id, position);
