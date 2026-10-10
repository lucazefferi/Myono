SET LOCAL lock_timeout = '5s';

-- V158__a_workout_recorded_live.sql
--
-- La corsa dal vivo nell'app (lotto 1 dei moduli in esecuzione, 10/10): corsa, trail e bici misurati con il GPS del
-- telefono, salvati con «Salva allenamento» come una seduta gia' finita. Il «Documento Funzionale Allenamenti» di Luca e i
-- suoi mockup; docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md, docs/DECISIONI.md 2026-10-10 (11).
--
-- workout_sessions, quattro colonne per i totali misurati sul telefono, nulle su ogni seduta di prima e su quelle di una
-- scheda (le loro misure sono le ripetute):
--   moving_s    il tempo in movimento, senza le pause; la durata e' fra started_at e finished_at. Non nullo vuol dire
--               «registrata dal vivo»: una colonna sola per il segno, e non una sua (era tracked, GPS o CLOCK, tolta
--               nella revisione del lotto 1 perche' diceva la stessa cosa di distance_m IS NOT NULL);
--   distance_m  i metri del GPS; nulla quando il GPS non c'era (si misura solo il tempo);
--   pauses      quante volte si e' premuto PAUSA;
--   client_key  la chiave che il telefono da' all'allenamento: un doppio tocco su «Salva», o un secondo invio dopo una
--               rete caduta, ritrova la seduta gia' scritta invece di farne due (l'indice unico qui sotto).
--
-- LA POSIZIONE NON C'E', DI PROPOSITO: al server arrivano solo numeri (Luca, 10/10: «resta sul telefono»). Nessuna colonna
-- qui puo' tenere una coordinata, e una traccia, se un giorno servira', sara' una decisione nuova (DA-FARE §13.2).
--
-- chk_workout_sessions_sport prende CYCLING: la bici si registra dal vivo, anche se non ha ancora schede (DA-FARE §37,
-- decisione 10). Rifatto con l'elenco intero di V154 e un valore in piu'.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. E' la storia dell'atleta: resta finche' resta la seduta, e la seduta va via con
-- l'account e il reset (ON DELETE CASCADE, V12) o con la sua X.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: quattro colonne vuote, un indice, un vincolo rifatto.

ALTER TABLE workout_sessions ADD COLUMN distance_m INTEGER;
ALTER TABLE workout_sessions ADD COLUMN moving_s INTEGER;
ALTER TABLE workout_sessions ADD COLUMN pauses SMALLINT;
ALTER TABLE workout_sessions ADD COLUMN client_key UUID;

-- I limiti sono quelli del server (LiveWorkoutService): trecento chilometri, dodici ore, cinquecento pause.
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_distance
    CHECK (distance_m IS NULL OR distance_m BETWEEN 1 AND 300000);
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_moving
    CHECK (moving_s IS NULL OR moving_s BETWEEN 1 AND 43200);
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_pauses
    CHECK (pauses IS NULL OR pauses BETWEEN 0 AND 500);
-- Una seduta dal vivo ha sempre il tempo in movimento, le pause (anche zero) e la chiave del telefono, e le altre non ne
-- hanno nessuno; la distanza solo lei, e non sempre (senza GPS si misura il tempo).
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_live
    CHECK ((moving_s IS NULL) = (pauses IS NULL) AND (moving_s IS NULL) = (client_key IS NULL)
           AND (moving_s IS NOT NULL OR distance_m IS NULL));

-- Parte da user_id, come ogni indice di una tabella con un atleta; le righe senza chiave (tutte quelle di prima) non ci
-- sono.
CREATE UNIQUE INDEX uq_workout_sessions_client_key ON workout_sessions (user_id, client_key)
    WHERE client_key IS NOT NULL;

ALTER TABLE workout_sessions DROP CONSTRAINT chk_workout_sessions_sport;
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_sport
    CHECK (sport IN ('RUNNING', 'TRAIL', 'CYCLING', 'STRENGTH', 'WALKING', 'HIKING', 'SWIMMING', 'HYROX', 'OCR',
                     'CROSSFIT'));
