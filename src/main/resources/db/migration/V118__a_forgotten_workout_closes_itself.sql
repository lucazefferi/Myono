SET LOCAL lock_timeout = '5s';

-- S-080, regole di Davide del 25/09: una seduta dimenticata aperta si chiude da sola due ore dopo
-- l'ultima serie spuntata, e la sua durata va fino a quella serie; una seduta scritta dopo prende la
-- durata che l'atleta dichiara. Prima una seduta aperta 14 ore scriveva «Calorie totali 1475», e una
-- scritta dopo in tre minuti valeva 78 kcal invece di circa 236.
--
-- Chi cancella da qui: nessuno a parte. Sono due colonne di righe che sono la storia dell'atleta, e
-- se ne vanno con la seduta e con l'account (ON DELETE CASCADE, V12).

-- Quando la serie è stata spuntata. Vuota quando non lo è.
ALTER TABLE workout_set_logs ADD COLUMN completed_at TIMESTAMPTZ;

-- La durata scritta dall'atleta, in minuti; vuota quando vale l'orologio.
ALTER TABLE workout_sessions ADD COLUMN stated_minutes SMALLINT
    CONSTRAINT workout_sessions_stated_minutes_range CHECK (stated_minutes BETWEEN 1 AND 600);

-- Il giro ogni dieci minuti legge solo le sedute aperte: poche in ogni momento, fra tutti gli atleti.
CREATE INDEX idx_workout_sessions_open ON workout_sessions (started_at) WHERE finished_at IS NULL;

-- Le serie spuntate prima di questa colonna, nelle sedute ancora aperte: adesso. Così chi sta
-- allenandosi durante il deploy ha due ore da qui, e non viene chiuso all'ora d'inizio.
UPDATE workout_set_logs l
   SET completed_at = now()
  FROM workout_exercise_notes n
  JOIN workout_sessions s ON s.id = n.session_id
 WHERE l.exercise_note_id = n.id
   AND s.finished_at IS NULL
   AND l.completed;
