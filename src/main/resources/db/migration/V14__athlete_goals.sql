-- V14__athlete_goals.sql
-- What the athlete is training for, and the two measurements that only make sense next to it.
--
-- A TABLE, NOT A SET OF BOOLEAN COLUMNS ON users. Ten flags today, and the eleventh goal would be a
-- migration plus a column plus a form field plus a query change. One row per goal selected is the
-- same shape user_disciplines already uses, and adding a value to the enum is then the whole change.
--
-- SEPARATE FROM user_disciplines, deliberately. A discipline is what the athlete *does* - running,
-- weights - and decides which figures the dashboard can compute at all. A goal is what they are
-- doing it *for*. Two athletes who both tick "running" want different things from the coach if one
-- is training for a marathon and the other runs to clear their head, and collapsing the two
-- questions into one would lose exactly that.
--
-- THE TARGET WEIGHT LIVES ON users, not here. It is one number per athlete, not one per goal, and
-- putting it on the WEIGHT_TARGET row would make it disappear the moment they unticked the box and
-- reappear as null when they changed their mind. On users it survives, which is what somebody
-- toggling a goal off and on again expects.
--
-- WAIST AND WRIST ARE OPTIONAL AND STAY MEASUREMENTS. They are stored so the athlete can watch them
-- change, which is a real and honest use: a waist that shrinks while weight holds is exactly what
-- body recomposition looks like. What is deliberately NOT here is a derived body-fat percentage.
-- Circumference methods carry an error of four to five percentage points on an individual, and need
-- inputs this profile does not ask for. Printing "BF 18.4%" two centimetres from a banner that says
-- we give no health advice would be a contradiction the athlete would notice - so the numbers are
-- kept and the inference is not made.

CREATE TABLE user_goals (
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    goal       VARCHAR(24) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_user_goals PRIMARY KEY (user_id, goal)
);

COMMENT ON TABLE user_goals IS
    'One row per goal the athlete has selected. The vocabulary is AthleteGoal.';

ALTER TABLE users
    -- The weight they are aiming for, up or down. Bounded by the same reasoning as every other range
    -- in this schema: wide enough for anyone, tight enough to catch a typed extra zero. The real
    -- guardrail is in WeightGuardrail, which refuses a target below a safe BMI for their height -
    -- this check only stops nonsense reaching the column.
    ADD COLUMN target_weight_kg NUMERIC(5, 2),
    -- Optional, and useful on their own. Centimetres.
    ADD COLUMN waist_cm NUMERIC(5, 1),
    ADD COLUMN wrist_cm NUMERIC(5, 1),

    ADD CONSTRAINT chk_users_target_weight
        CHECK (target_weight_kg IS NULL OR target_weight_kg BETWEEN 30 AND 400),
    ADD CONSTRAINT chk_users_waist
        CHECK (waist_cm IS NULL OR waist_cm BETWEEN 40 AND 250),
    ADD CONSTRAINT chk_users_wrist
        CHECK (wrist_cm IS NULL OR wrist_cm BETWEEN 10 AND 30);
