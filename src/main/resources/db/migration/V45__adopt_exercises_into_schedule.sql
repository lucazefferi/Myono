-- Exercises added during a workout, and whether the athlete has been asked about keeping them.
--
-- Two changes, both for the same reported behaviour: an athlete running a schedule wants to add an
-- exercise the schedule does not have - the rack was taken, or they felt like one more - and at the
-- end wants to be asked which of those to keep in the schedule for next time.
--
-- 1. adoption_answered records that the question has been answered, either way. It cannot be
--    inferred: after keeping every exercise the session has no added ones left, which looks exactly
--    like a session that had none, and after declining it has all of them, which looks exactly like
--    a session that was never asked. Without the column a workout where the athlete said "none of
--    these" would be asked again on every visit, for ever.
--
-- 2. plan_exercise_id already exists and already allows NULL, which is what marks an exercise as
--    added rather than planned. Nothing to change in the schema; what changed is in the entity,
--    where the column was mapped updatable = false. That was correct while the only writer was the
--    copy taken when a workout starts, and it silently defeated adoption: Hibernate leaves an
--    unupdatable column out of every UPDATE, so keeping an exercise would have created the schedule
--    entry and never linked back to it. Noted here because the schema alone does not explain it.

ALTER TABLE workout_sessions
    ADD COLUMN adoption_answered BOOLEAN NOT NULL DEFAULT FALSE;

-- Every workout that already exists was never offered the prompt, and its exercises all came from a
-- schedule anyway. Marking them answered keeps the question for workouts from here on, rather than
-- greeting the athlete with it on a session from three weeks ago the first time they open it.
UPDATE workout_sessions SET adoption_answered = TRUE WHERE finished_at IS NOT NULL;
