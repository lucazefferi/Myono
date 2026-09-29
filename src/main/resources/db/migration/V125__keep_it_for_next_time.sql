SET LOCAL lock_timeout = '5s';

-- «Memorizza per prossime sedute» (Luca, 29/09): a set added during a workout, to a planned exercise or to one added there, can be kept
-- in the schedule from the next workout on. Two flags, and nothing else: which sets were added in the session (a planned set with empty
-- planned columns looks the same as an added one, so the columns cannot tell), and whether the athlete ticked the box on the exercise.
-- Both are the athlete's history and go with the account, like the rows they sit on. Constant defaults: no rewrite of either table.

ALTER TABLE workout_exercise_notes
    ADD COLUMN keep_in_plan boolean NOT NULL DEFAULT false;

ALTER TABLE workout_set_logs
    ADD COLUMN added_during_session boolean NOT NULL DEFAULT false;
