-- V107__what_an_exercise_loads.sql
--
-- Che cosa carica un esercizio, e cosa fare quando carica le gambe il giorno prima delle ripetute.
--
-- CHIESTO COSI': "la palestra il giorno prima delle ripetute va bene purche' sia una scheda che non
-- prevede gambe pesanti; nel caso il coach deve avvisare in home e mostrare un messaggio a inizio
-- scheda quando si esegue una scheda, proporre di eliminare esercizi di gambe pesanti da quella
-- scheda solo per quella seduta e proporre nel caso delle alternative piu' leggere". E poi: "ogni
-- nuovo inserimento di un esercizio in una scheda viene letto, interpretato e salvato per il futuro.
-- Se cambia un esercizio si deve rileggere e reinterpretare solo quell'esercizio, non tutta la
-- scheda".
--
-- 1. training_plan_exercises: il carico (muscle_load), il nome per cui e' stato letto (read_name) e
--    l'alternativa piu' leggera. Il nome dell'esercizio e' testo libero, quindi la lettura la fa una
--    tabella in Java per i nomi comuni e il modello per gli altri (ExerciseReader), UNA volta: si
--    rilegge solo la riga in cui read_name non e' piu' uguale a name, cioe' l'esercizio cambiato.
--    NULL vuol dire "non ancora letto", e chi legge lo tratta come sconosciuto, non come leggero.
--    set_by_athlete: la correzione dell'atleta, che una rilettura non sovrascrive.
--
-- 2. workout_exercise_notes (la riga di un esercizio dentro una seduta, nonostante il nome): tolto
--    per oggi, e il nome che aveva prima di essere sostituito con l'alternativa. Solo per quella
--    seduta: la scheda non cambia.
--
-- RETENTION: tutto sta sulla scheda o sulla seduta, e se ne va con loro. Nessun lavoro nuovo.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: colonne vuote.

ALTER TABLE training_plan_exercises ADD COLUMN muscle_load VARCHAR(16);
ALTER TABLE training_plan_exercises ADD COLUMN read_name VARCHAR(120);
ALTER TABLE training_plan_exercises ADD COLUMN lighter_alternative VARCHAR(120);
ALTER TABLE training_plan_exercises ADD COLUMN load_set_by_athlete BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE training_plan_exercises ADD CONSTRAINT chk_training_plan_exercises_muscle_load
    CHECK (muscle_load IS NULL OR muscle_load IN (
        'HEAVY_LEGS', 'LIGHT_LEGS', 'UPPER', 'CORE', 'CONDITIONING', 'OTHER'));

COMMENT ON COLUMN training_plan_exercises.muscle_load IS
    'Che cosa carica (ExerciseLoad). NULL: non ancora letto, trattato come sconosciuto.';
COMMENT ON COLUMN training_plan_exercises.read_name IS
    'Il nome per cui muscle_load e'' stato letto: diverso da name vuol dire da rileggere.';

ALTER TABLE workout_exercise_notes ADD COLUMN left_out BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE workout_exercise_notes ADD COLUMN replaced_from VARCHAR(120);

COMMENT ON COLUMN workout_exercise_notes.left_out IS
    'Tolto per questa seduta, di proposito (gambe pesanti prima di una corsa dura).';
COMMENT ON COLUMN workout_exercise_notes.replaced_from IS
    'Il nome della scheda, quando in questa seduta e'' stato sostituito con un''alternativa.';
