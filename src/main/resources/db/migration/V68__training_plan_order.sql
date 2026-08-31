-- V68__training_plan_order.sql
-- The order the athlete's gym schedules are listed in, decided by the athlete.
--
-- The library was ordered by updated_at DESC, which is the order things were last touched and not an
-- order anybody chose. Three schedules called A-Forza, B-Metabolico and C-Ipertrofia came out C, A,
-- B, and the letters are there precisely because the sequence means something: "mi urta avere ordine
-- sballato delle lettere".
--
-- A COLUMN RATHER THAN SORTING BY NAME. Alphabetical would fix these three and nothing else - a
-- schedule called "Gambe" belongs after "Petto" for its owner and before it in the alphabet - and it
-- would put the order back out of the athlete's hands, which is where it just came from.
--
-- BACKFILLED IN THE ORDER THE LIST IS SHOWING TODAY, so nothing jumps on the first load after this
-- deploys: whoever opens the page sees what they saw yesterday, and can then move it.
--
-- SMALLINT NOT NULL, like the position on a day and on an exercise. Numbered from 1 per athlete;
-- ties fall back to updated_at DESC, which is what a new schedule sits on until it is moved.

ALTER TABLE training_plans
    ADD COLUMN position SMALLINT NOT NULL DEFAULT 0;

WITH ordered AS (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY updated_at DESC) AS place
    FROM training_plans
)
UPDATE training_plans
SET position = ordered.place
FROM ordered
WHERE training_plans.id = ordered.id;

CREATE INDEX idx_training_plans_user_position ON training_plans (user_id, position);

COMMENT ON COLUMN training_plans.position IS
    'Where this schedule sits in its owner''s library, lowest first. Moved a place at a time.';
