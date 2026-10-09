SET LOCAL lock_timeout = '5s';

-- V157__a_block_has_its_sets.sql
--
-- Le serie dentro ai blocchi di una scheda degli altri sport, come le serie di un esercizio della palestra (Luca, 09/10:
-- «ogni blocco deve essere suddiviso in serie come succede per palestra [...] potrei avere due serie dello stesso blocco e
-- voler fare recupero o avere un passo o una distanza diversa»; mock approvato, «Sì, così»). DA-FARE §37.
--
-- training_plan_block_sets: una riga per serie, con la sua misura (i metri o il tempo), il suo passo e il suo recupero.
-- Prima il blocco aveva le ripetizioni e una misura sola per tutte: «6 × 1000 m a 4:30/km, recupero 1:30». Le schede che
-- ci sono si copiano qui una serie per ripetizione, con il recupero su tutte tranne l'ultima (era «fra le ripetizioni»;
-- su un blocco da una ripetizione sola resta, per non perdere niente di scritto).
--
-- training_plan_blocks.measure: «Distanza» o «Tempo», le due pastiglie del blocco. Una colonna e non una deduzione dalle
-- serie: una serie appena aggiunta, o svuotata, non ha ancora una misura, e il blocco deve ricordarsi lo stesso cosa chiede.
--
-- LE COLONNE VECCHIE DEL BLOCCO RESTANO, E NON SI SCRIVONO PIU' (repeats, distance_m, duration_s, target, recovery_s): durante
-- il rilascio il contenitore vecchio serve ancora per qualche decina di secondi, e le legge. Si tolgono con una migrazione
-- dopo (OPERAZIONI.md, V157).
--
-- workout_block_reps.plan_*: il piano della ripetuta, copiato dalla sua serie a «Esegui». Null sulle ripetute di prima e su
-- quelle aggiunte in seduta: il tracker prende quello del blocco (WorkoutBlockLogView), come faceva.
--
-- UNIQUE (user_id, id) su training_plan_blocks e' cio' a cui punta la chiave esterna composta delle serie, come i blocchi
-- con la scheda (V149): il database rifiuta una serie con un atleta diverso da quello del blocco.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. Le serie sono la scheda, e vanno via con il blocco (ON DELETE CASCADE), e quindi
-- con la scheda, l'account e il reset. Al piu' cinquanta per blocco (BlockFields.MOST_REPEATS), venti blocchi per scheda.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella copiata dai blocchi, cinque colonne, tre vincoli.

ALTER TABLE training_plan_blocks ADD COLUMN measure VARCHAR(8) NOT NULL DEFAULT 'DISTANCE';
ALTER TABLE training_plan_blocks ADD CONSTRAINT chk_training_plan_blocks_measure CHECK (measure IN ('DISTANCE', 'TIME'));
UPDATE training_plan_blocks SET measure = 'TIME' WHERE duration_s IS NOT NULL;
ALTER TABLE training_plan_blocks ADD CONSTRAINT uq_training_plan_blocks_user_block UNIQUE (user_id, id);

CREATE TABLE training_plan_block_sets (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL,
    block_id    UUID NOT NULL,
    position    SMALLINT NOT NULL,
    distance_m  INTEGER,
    duration_s  INTEGER,
    target      VARCHAR(40),
    recovery_s  INTEGER,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_training_plan_block_sets_owner
        FOREIGN KEY (user_id, block_id)
        REFERENCES training_plan_blocks(user_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_training_plan_block_sets_position CHECK (position BETWEEN 1 AND 50),
    CONSTRAINT chk_training_plan_block_sets_distance CHECK (distance_m IS NULL OR distance_m BETWEEN 1 AND 100000),
    CONSTRAINT chk_training_plan_block_sets_duration CHECK (duration_s IS NULL OR duration_s BETWEEN 1 AND 36000),
    CONSTRAINT chk_training_plan_block_sets_recovery CHECK (recovery_s IS NULL OR recovery_s BETWEEN 1 AND 3600),
    CONSTRAINT chk_training_plan_block_sets_one_measure CHECK (distance_m IS NULL OR duration_s IS NULL)
);

-- La chiave esterna ha il suo indice, e parte da user_id: il blocco legge le sue serie in ordine.
CREATE INDEX idx_training_plan_block_sets_owner ON training_plan_block_sets (user_id, block_id, position);

CREATE TRIGGER trg_training_plan_block_sets_updated_at BEFORE UPDATE ON training_plan_block_sets
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

INSERT INTO training_plan_block_sets (id, user_id, block_id, position, distance_m, duration_s, target, recovery_s)
SELECT gen_random_uuid(), b.user_id, b.id, n::smallint, b.distance_m, b.duration_s, b.target,
       CASE WHEN n < b.repeats OR b.repeats = 1 THEN b.recovery_s END
  FROM training_plan_blocks b
 CROSS JOIN LATERAL generate_series(1, b.repeats) AS n;

ALTER TABLE workout_block_reps ADD COLUMN plan_distance_m INTEGER;
ALTER TABLE workout_block_reps ADD COLUMN plan_duration_s INTEGER;
ALTER TABLE workout_block_reps ADD COLUMN plan_target VARCHAR(40);
ALTER TABLE workout_block_reps ADD COLUMN plan_recovery_s INTEGER;
ALTER TABLE workout_block_reps ADD CONSTRAINT chk_workout_block_reps_plan_distance
    CHECK (plan_distance_m IS NULL OR plan_distance_m BETWEEN 1 AND 100000);
ALTER TABLE workout_block_reps ADD CONSTRAINT chk_workout_block_reps_plan_duration
    CHECK (plan_duration_s IS NULL OR plan_duration_s BETWEEN 1 AND 36000);
ALTER TABLE workout_block_reps ADD CONSTRAINT chk_workout_block_reps_plan_recovery
    CHECK (plan_recovery_s IS NULL OR plan_recovery_s BETWEEN 1 AND 3600);
