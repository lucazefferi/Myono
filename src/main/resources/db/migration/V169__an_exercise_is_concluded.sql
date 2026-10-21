SET LOCAL lock_timeout = '5s';

-- V169__an_exercise_is_concluded.sql
--
-- «Concludi e salva esercizio» (Luca, 21/10, con la cattura dell'esecuzione di una scheda: un bottone sotto ogni
-- esercizio; «solo le serie spuntate a destra contano come fatte», e l'esercizio concluso «diventa non modificabile»).
-- docs/DECISIONI.md 2026-10-21 (3).
--
-- workout_exercise_notes.concluded_at: quando l'atleta ha concluso l'esercizio, o null finche' non l'ha fatto. Da li' il
-- server non scrive piu' niente su quella riga e sulle sue serie (WorkoutSessionService.openExercise). Un istante e non
-- un booleano perche' dice anche quando: costa lo stesso, e il riepilogo potra' leggerlo.
--
-- Una colonna nullable senza default: su PostgreSQL l'aggiunta tocca solo il catalogo, e le righe di prima restano non
-- concluse, cioe' come sono oggi.
--
-- CHI CANCELLA, E QUANDO: la riga dell'esercizio, con la seduta (ON DELETE CASCADE).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota.

ALTER TABLE workout_exercise_notes ADD COLUMN concluded_at TIMESTAMPTZ;
