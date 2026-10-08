SET LOCAL lock_timeout = '5s';

-- V149__a_schedule_for_every_sport.sql
--
-- La scheda per ogni sport: lo sport della scheda, e i blocchi di una scheda che non e' di palestra.
--
-- CHIESTO COSI' (Luca, 08/10): «vorrei estendere il concetto di scheda a tutti gli sport, quindi devo poter creare una
-- scheda per i vari sport». DA-FARE §37, lotto L1. Una scheda di palestra resta fatta di esercizi e serie
-- (training_plan_exercises, training_plan_sets); una di corsa, nuoto, Hyrox o delle altre discipline e' fatta di blocchi
-- semplici, un livello: riscaldamento, lavoro, recupero, defaticamento, ognuno con le ripetizioni, una distanza o un
-- tempo, un bersaglio scritto («4:38/km», «Z2»), il recupero fra le ripetizioni e, per Hyrox, la stazione.
--
-- training_plans.sport: le schede che ci sono diventano tutte STRENGTH, ed e' quello che erano. Il default e' una
-- costante, quindi la colonna si aggiunge senza riscrivere la tabella; il CHECK sono le discipline programmabili
-- (SportType.plannable()): niente bici, che diventa una disciplina vera in un lotto suo.
--
-- UNIQUE (user_id, id) su training_plans e' cio' a cui punta la chiave esterna composta dei blocchi, come activity_laps
-- con activities: un blocco porta l'atleta della sua scheda, e il database rifiuta un blocco con un user_id diverso da
-- quello della scheda. Servira' anche al legame piano->scheda (lotto L2).
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. I blocchi sono la scheda, e vanno via con lei (ON DELETE CASCADE) e quindi
-- con l'account e con il reset. Al piu' venti per scheda (TrainingPlan.MOST_BLOCKS), cinquanta schede per atleta.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna, due vincoli, una tabella vuota.

ALTER TABLE training_plans
    ADD COLUMN sport VARCHAR(10) NOT NULL DEFAULT 'STRENGTH';
ALTER TABLE training_plans ADD CONSTRAINT chk_training_plans_sport
    CHECK (sport IN ('RUNNING', 'TRAIL', 'STRENGTH', 'WALKING', 'HIKING', 'SWIMMING', 'HYROX', 'OCR', 'CROSSFIT'));
ALTER TABLE training_plans ADD CONSTRAINT uq_training_plans_user_plan UNIQUE (user_id, id);

CREATE TABLE training_plan_blocks (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL,
    plan_id     UUID NOT NULL,
    position    SMALLINT NOT NULL,
    kind        VARCHAR(8) NOT NULL,
    repeats     SMALLINT NOT NULL DEFAULT 1,
    distance_m  INTEGER,
    duration_s  INTEGER,
    target      VARCHAR(40),
    recovery_s  INTEGER,
    station     VARCHAR(17),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_training_plan_blocks_owner
        FOREIGN KEY (user_id, plan_id)
        REFERENCES training_plans(user_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_training_plan_blocks_position CHECK (position BETWEEN 1 AND 20),
    CONSTRAINT chk_training_plan_blocks_kind CHECK (kind IN ('WARMUP', 'WORK', 'RECOVERY', 'COOLDOWN')),
    CONSTRAINT chk_training_plan_blocks_repeats CHECK (repeats BETWEEN 1 AND 50),
    CONSTRAINT chk_training_plan_blocks_distance CHECK (distance_m IS NULL OR distance_m BETWEEN 1 AND 100000),
    CONSTRAINT chk_training_plan_blocks_duration CHECK (duration_s IS NULL OR duration_s BETWEEN 1 AND 36000),
    CONSTRAINT chk_training_plan_blocks_recovery CHECK (recovery_s IS NULL OR recovery_s BETWEEN 1 AND 3600),
    -- Una distanza o un tempo, non tutti e due: «1.000 m in 4 minuti» e' un bersaglio, e va nel bersaglio.
    CONSTRAINT chk_training_plan_blocks_one_measure CHECK (distance_m IS NULL OR duration_s IS NULL),
    CONSTRAINT chk_training_plan_blocks_station CHECK (station IS NULL
        OR station IN ('SKI_ERG', 'SLED_PUSH', 'SLED_PULL', 'BURPEE_BROAD_JUMP', 'ROWING', 'FARMERS_CARRY',
                       'SANDBAG_LUNGES', 'WALL_BALLS'))
);

-- La chiave esterna ha il suo indice, e parte da user_id: la scheda legge i suoi blocchi in ordine.
CREATE INDEX idx_training_plan_blocks_owner ON training_plan_blocks (user_id, plan_id, position);

CREATE TRIGGER trg_training_plan_blocks_updated_at BEFORE UPDATE ON training_plan_blocks
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
