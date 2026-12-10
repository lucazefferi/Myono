SET LOCAL lock_timeout = '5s';

-- «Braccio singolo» / «Gamba singola» on an exercise of a workout (10/12, Davide): ticked, each set has two ticks, left
-- and right, and the set is done when both are. The reps are per side. Part of the athlete's workout history, deleted
-- with the workout and the account; no personal data.
ALTER TABLE workout_exercise_notes ADD COLUMN single_limb BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE workout_set_logs ADD COLUMN left_done BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE workout_set_logs ADD COLUMN right_done BOOLEAN NOT NULL DEFAULT FALSE;

-- «Memorizza appunto» (10/12, Davide): the athlete's note on an exercise, kept on the exercise of the schedule and copied
-- into the next workouts of that schedule until the box is unticked. Deleted with the schedule and the account.
ALTER TABLE workout_exercise_notes ADD COLUMN note_kept BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE training_plan_exercises ADD COLUMN kept_note VARCHAR(500);
