SET LOCAL lock_timeout = '5s';

-- V144__an_exercise_eased_for_a_pain.sql
--
-- La scelta dell'atleta davanti all'avviso del dolore, su un esercizio di un allenamento (lotto 2 del dolore, 06/10).
--
-- CHIESTO COSI' (Luca, 05/10, sui mock): sopra l'esercizio che carica la zona che fa male, «Usa 50 kg» / «Tieni 62,5 kg»,
-- e dopo averlo usato «Rimetti 62,5 kg». La scelta deve restare: ogni spunta ridisegna la carta, e un avviso che torna
-- a chiedere dopo «Tieni» e' un avviso che si impara a ignorare.
--
-- TRE STATI: nullo = non ha ancora scelto; FALSE = ha tenuto il carico; TRUE = ha usato il carico piu' leggero, almeno
-- una volta in questo allenamento. TRUE resta anche dopo «Rimetti»: una serie fatta leggera prima di rimettere il carico
-- finirebbe nella scheda a «Termina». Un esercizio TRUE non conta per la scheda (WorkoutExerciseLog.countsForThePlan):
-- ne' il carico riscritto, ne' la progressione, ne' «l'ultima volta» del coach.
--
-- Senza default e annullabile: su una tabella grande e' solo metadato, nessuna riga si riscrive.
--
-- RETENTION: invariata, e' la storia degli allenamenti dell'atleta (cascata dalla seduta).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna.

ALTER TABLE workout_exercise_notes ADD COLUMN pain_eased BOOLEAN;

COMMENT ON COLUMN workout_exercise_notes.pain_eased IS
    'Davanti all''avviso del dolore: null non ha scelto, FALSE ha tenuto il carico, TRUE l''ha alleggerito (e non conta per la scheda).';
