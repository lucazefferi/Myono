SET LOCAL lock_timeout = '5s';

-- V232__another_sport_saves_live.sql
--
-- «Altro sport» registrato dal vivo si salva (Luca, 15/11, a fine motocross: «Non mi fa salvare allenamento», e la pagina
-- «Non sono riuscito a salvarlo: l'allenamento resta sul telefono»). Dall'08/11 «Altro sport» si avvia a tempo
-- (LiveWorkoutService.TIME_ONLY, docs/DECISIONI.md 2026-11-08 (8)) e la seduta dal vivo ha lo sport OTHER, ma il vincolo di
-- workout_sessions.sport (V158) non l'aveva: ogni «Salva allenamento» era un vincolo violato. docs/DECISIONI.md 2026-11-15 (1).
--
-- chk_workout_sessions_sport prende OTHER. Rifatto con l'elenco intero di V158 e un valore in piu'.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia, come in V158. E' la storia dell'atleta: resta finche' resta la seduta, e la
-- seduta va via con l'account e il reset (ON DELETE CASCADE, V12) o con la sua X.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: un vincolo rifatto, nessuna riga toccata.

ALTER TABLE workout_sessions DROP CONSTRAINT chk_workout_sessions_sport;
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_sport
    CHECK (sport IN ('RUNNING', 'TRAIL', 'CYCLING', 'STRENGTH', 'WALKING', 'HIKING', 'SWIMMING', 'HYROX', 'OCR',
                     'CROSSFIT', 'OTHER'));
