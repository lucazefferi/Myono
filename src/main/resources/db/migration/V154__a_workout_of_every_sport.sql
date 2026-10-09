SET LOCAL lock_timeout = '5s';

-- V154__a_workout_of_every_sport.sql
--
-- «Esegui scheda» per gli sport a blocchi: la seduta di una scheda di corsa, nuoto, Hyrox e degli altri sport si segue
-- dal tracker come quella della palestra (Luca, 09/10, mock approvati: una carta per blocco, una riga per ripetuta con
-- tempo, distanza o passo, recupero e la spunta; la seduta e' fatta con «Termina»). DA-FARE §37, lotto L5.
--
-- workout_sessions.sport: lo sport della seduta. Le sedute che ci sono diventano tutte STRENGTH, ed e' quello che erano
-- (fino a oggi il tracker era solo della palestra). Il default e' una costante, quindi la colonna si aggiunge senza
-- riscrivere la tabella; il CHECK sono gli sport delle schede (chk_training_plans_sport, V149).
--
-- workout_blocks e workout_block_reps sono i blocchi e le ripetute di una seduta a blocchi, come workout_exercise_notes e
-- workout_set_logs lo sono per la palestra: il piano copiato all'inizio (la scheda puo' cambiare dopo, e la seduta deve
-- dire cosa c'era quel giorno) e accanto quello che e' stato fatto - il tempo, la distanza, il recupero, la spunta e
-- quando e' stata messa (la seduta dimenticata si chiude da sola dopo l'ultima, come per le serie, V118).
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. E' la storia dell'atleta: va via con la seduta (ON DELETE CASCADE), con la
-- seduta l'account e il reset. Al piu' venti blocchi per seduta e cinquanta ripetute per blocco, come la scheda.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna, due tabelle vuote.

ALTER TABLE workout_sessions
    ADD COLUMN sport VARCHAR(10) NOT NULL DEFAULT 'STRENGTH';
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_sport
    CHECK (sport IN ('RUNNING', 'TRAIL', 'STRENGTH', 'WALKING', 'HIKING', 'SWIMMING', 'HYROX', 'OCR', 'CROSSFIT'));

CREATE TABLE workout_blocks (
    id                    UUID PRIMARY KEY,
    session_id            UUID NOT NULL REFERENCES workout_sessions(id) ON DELETE CASCADE,
    position              SMALLINT NOT NULL,
    kind                  VARCHAR(8) NOT NULL,
    -- Il piano del blocco, copiato dalla scheda: la misura (una distanza o un tempo), il bersaglio, il recupero.
    distance_m            INTEGER,
    duration_s            INTEGER,
    target                VARCHAR(40),
    recovery_s            INTEGER,
    station               VARCHAR(17),
    -- Un blocco aggiunto in seduta: resta della seduta, la scheda non cambia.
    added_during_session  BOOLEAN NOT NULL DEFAULT FALSE,
    note                  VARCHAR(500),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_workout_blocks_position CHECK (position BETWEEN 1 AND 40),
    CONSTRAINT chk_workout_blocks_kind CHECK (kind IN ('WARMUP', 'WORK', 'RECOVERY', 'COOLDOWN')),
    CONSTRAINT chk_workout_blocks_distance CHECK (distance_m IS NULL OR distance_m BETWEEN 1 AND 100000),
    CONSTRAINT chk_workout_blocks_duration CHECK (duration_s IS NULL OR duration_s BETWEEN 1 AND 36000),
    CONSTRAINT chk_workout_blocks_recovery CHECK (recovery_s IS NULL OR recovery_s BETWEEN 1 AND 3600),
    CONSTRAINT chk_workout_blocks_one_measure CHECK (distance_m IS NULL OR duration_s IS NULL),
    CONSTRAINT chk_workout_blocks_station CHECK (station IS NULL
        OR station IN ('SKI_ERG', 'SLED_PUSH', 'SLED_PULL', 'BURPEE_BROAD_JUMP', 'ROWING', 'FARMERS_CARRY',
                       'SANDBAG_LUNGES', 'WALL_BALLS'))
);

-- La chiave esterna ha il suo indice: la seduta legge i suoi blocchi in ordine.
CREATE INDEX idx_workout_blocks_session ON workout_blocks (session_id, position);

CREATE TRIGGER trg_workout_blocks_updated_at BEFORE UPDATE ON workout_blocks
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE workout_block_reps (
    id                    UUID PRIMARY KEY,
    block_id              UUID NOT NULL REFERENCES workout_blocks(id) ON DELETE CASCADE,
    position              SMALLINT NOT NULL,
    -- Quello che e' stato fatto: il tempo, la distanza (su un blocco a tempo), il recupero dopo.
    time_s                INTEGER,
    distance_m            INTEGER,
    recovery_s            INTEGER,
    completed             BOOLEAN NOT NULL DEFAULT FALSE,
    completed_at          TIMESTAMPTZ,
    added_during_session  BOOLEAN NOT NULL DEFAULT FALSE,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_workout_block_reps_position CHECK (position BETWEEN 1 AND 50),
    CONSTRAINT chk_workout_block_reps_time CHECK (time_s IS NULL OR time_s BETWEEN 1 AND 36000),
    CONSTRAINT chk_workout_block_reps_distance CHECK (distance_m IS NULL OR distance_m BETWEEN 1 AND 100000),
    CONSTRAINT chk_workout_block_reps_recovery CHECK (recovery_s IS NULL OR recovery_s BETWEEN 0 AND 3600)
);

CREATE INDEX idx_workout_block_reps_block ON workout_block_reps (block_id, position);

CREATE TRIGGER trg_workout_block_reps_updated_at BEFORE UPDATE ON workout_block_reps
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
