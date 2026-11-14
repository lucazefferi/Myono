SET LOCAL lock_timeout = '5s';
-- Un indice su due tabelle che crescono: si costruisce in pochi secondi, ma con un volume grande può volerci di più.
SET LOCAL statement_timeout = '10min';

-- V231__counted_from_the_database.sql
--
-- Due tetti per atleta contati dal database e non in memoria, perché un contatore in memoria riparte da zero a ogni
-- rilascio (S-244), e il volume del database è di 500 MB (S-008): «un account non riempie il disco» (14/11).
--
-- workout_sessions (user_id, created_at): quante sedute un atleta ha avviato nelle ultime 24 ore, e quante righe
-- portano (WorkoutStarts, WorkoutSessionRepository.startedSince). Sulla nascita della riga e non su started_at, che
-- si sposta indietro fino a un anno: una seduta spostata uscirebbe dal conto. Le righe di prima di V104 hanno
-- created_at nullo e non contano, ed è giusto: sono di più di un giorno fa.
--
-- activity_laps (user_id, source, created_at): quanti giri un telefono ha scritto per un atleta negli ultimi 30
-- giorni (HealthWorkoutService.MOST_LAPS_PER_MONTH, ActivityLapRepository.writtenSince). L'indice di V120 parte da
-- (user_id, activity_id) e avrebbe letto tutti i giri dell'atleta a ogni sincronizzazione del telefono.
--
-- CHI CANCELLA, E QUANDO: un indice se ne va con le righe che indicizza; nessuna tabella nuova, nessuna riga nuova.
-- QUANTO PESA: qualche decina di byte per riga, su tabelle di storia dell'atleta. NESSUN DATO PERSONALE.
CREATE INDEX IF NOT EXISTS idx_workout_sessions_user_created ON workout_sessions (user_id, created_at);
CREATE INDEX IF NOT EXISTS idx_activity_laps_user_source_created ON activity_laps (user_id, source, created_at);
