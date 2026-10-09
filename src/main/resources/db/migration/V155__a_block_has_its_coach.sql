SET LOCAL lock_timeout = '5s';

-- V155__a_block_has_its_coach.sql
--
-- «Chiedi al coach» sotto un blocco di una seduta a blocchi (09/10): era nel mock del tracker, e Luca l'ha chiesto subito
-- («Tutti e due subito», con «Trend tempi»). Come sotto un esercizio della palestra (workout_exercise_notes.ai_feedback,
-- V12): il commento si chiede una volta, resta scritto sul blocco e da li' in poi si rilegge, invece di pagare un'altra
-- chiamata per ridire la stessa cosa.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. E' della seduta, e va via con lei (ON DELETE CASCADE, V154), con l'account e
-- con il reset. Un commento per blocco, al piu'.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota.

ALTER TABLE workout_blocks ADD COLUMN ai_feedback TEXT;
