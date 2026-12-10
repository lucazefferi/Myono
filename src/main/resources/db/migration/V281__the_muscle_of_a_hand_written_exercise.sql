SET LOCAL lock_timeout = '5s';

-- The muscle group of an exercise the catalogue does not know (10/12, Davide: «qualsiasi esercizio scritto a mano si deve
-- chiedere all'utente di inserire che gruppo muscolare tocca tramite un menu a tendina»). On the exercise of a workout, the
-- athlete's choice; on the exercise of a schedule, the same choice kept for the next workouts. A name of the catalogue's
-- eighteen groups (CatalogExercise.Muscle), or null. No personal data; deleted with the workout, the schedule, the account.
ALTER TABLE workout_exercise_notes ADD COLUMN muscle VARCHAR(20);
ALTER TABLE training_plan_exercises ADD COLUMN muscle VARCHAR(20);

-- How a hand-written exercise added at the gym is done («un box per mettere un appunto su come eseguire l'esercizio»): one
-- from the schedule keeps it in training_plan_exercises.notes, «Come si esegue» of the schedule. The athlete's own words.
ALTER TABLE workout_exercise_notes ADD COLUMN how_to VARCHAR(300);
