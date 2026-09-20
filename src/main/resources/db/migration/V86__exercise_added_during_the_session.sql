-- V86__exercise_added_during_the_session.sql
--
-- «Aggiunto durante l'allenamento» diventa un fatto suo, invece di essere dedotto.
--
-- CHIESTO COSI': "devo poter decidere se aggiungerlo alla scheda o solo per questa volta,
-- ovviamente nello storico devo vedere che era un esercizio aggiunto durante l'allenamento".
--
-- Finora quel segno si leggeva da plan_exercise_id: nullo = aggiunto in palestra. Funzionava
-- finché le due cose coincidevano, e smettono di coincidere nel momento in cui l'atleta decide
-- di tenere l'esercizio anche nella scheda: lì la riga viene collegata alla voce nuova del piano
-- — è così che non le viene richiesto una seconda volta — e da quel momento lo storico lo
-- rileggeva come un esercizio previsto. Cioè la cosa che si voleva vedere spariva proprio quando
-- si rispondeva «sì».
--
-- Quindi due informazioni separate, perché sono due domande diverse:
--   plan_exercise_id        -> questa riga è collegata a una voce della scheda? (adozione,
--                              riscrittura dei valori a fine seduta)
--   added_during_session    -> com'è nata? (il segno «AGGIUNTO», che vale per sempre)
--
-- IL RIEMPIMENTO GUARDA IL PASSATO COM'ERA: per le righe già scritte la deduzione di prima è
-- l'unica verità disponibile, e per quelle adottate mesi fa dice «previsto» — è esattamente
-- quello che la pagina mostra oggi, quindi nessuno vede cambiare una seduta che ha già letto.
-- IL NOME DELLA TABELLA. L'esercizio di una seduta e' l'entita' WorkoutExerciseLog, ma la sua
-- tabella si chiama workout_exercise_notes: storica, creata dalla V12. La V64 ci si e' gia'
-- bruciata scrivendo workout_exercise_logs - la tabella non esiste, l'avvio fallisce, e su Postgres
-- il DDL e' transazionale quindi la migrazione si annulla per intero senza lasciare traccia.
ALTER TABLE workout_exercise_notes
    ADD COLUMN added_during_session BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE workout_exercise_notes
   SET added_during_session = TRUE
 WHERE plan_exercise_id IS NULL;
