SET LOCAL lock_timeout = '5s';

-- V179__the_recovery_has_its_own_row.sql
--
-- Il recupero ha una riga sua sotto ogni sessione, a tempo o a distanza (Luca, 26/10: «Il recupero mettilo in una riga a
-- parte del blocco, così si può scegliere se a secondi o a distanza come per le attività»; dei due mock scelta la B: una
-- riga per sessione, con il suo valore e il suo modo). docs/DECISIONI.md 2026-10-26 (15), docs/lavoro/DA-FARE.md §46.
--
-- training_plan_blocks.recovery_measure: le due pastiglie «Il recupero si misura a» del blocco, TIME o DISTANCE. TIME per
-- ogni blocco che c'e': fino a qui il recupero era solo in secondi. Un default costante: PostgreSQL non riscrive la tabella.
--
-- training_plan_block_sets.recovery_m: i metri del recupero dopo la sessione, quando il blocco lo misura a distanza. Uno
-- solo fra recovery_s e recovery_m, come distance_m e duration_s della sessione. Al piu' 5000 metri (BlockFields): un
-- recupero piu' lungo e' un blocco di corsa.
--
-- training_plan_block_sets.recovery_mode: come si fa il recupero di quella sessione (camminata, corsa lenta, da fermo).
-- Era uno per blocco (V165, training_plan_blocks.recovery_mode): si copia su ogni sessione del blocco che ha un recupero.
-- LA COLONNA DEL BLOCCO RESTA, E NON SI LEGGE PIU': il codice di prima la legge ancora per il minuto del rilascio, e si
-- toglie con una migrazione dopo (src/main/resources/db/CLAUDE.md, la regola del DROP nel rilascio dopo).
--
-- workout_blocks.recovery_m e workout_block_reps.plan_recovery_m: i metri del recupero copiati a «Esegui», come i
-- secondi; il tracker li scrive («recupero 200 m · corsa lenta») e i giri dell'orologio ci confrontano il giro del
-- recupero.
--
-- CHI CANCELLA, E QUANDO: niente di nuovo. Colonne di righe che ci sono, che se ne vanno con la scheda, la seduta,
-- l'account e il reset (ON DELETE CASCADE).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: colonne nuove, e un modo copiato dal blocco alle sue sessioni.

ALTER TABLE training_plan_blocks ADD COLUMN recovery_measure VARCHAR(8) NOT NULL DEFAULT 'TIME';
ALTER TABLE training_plan_blocks ADD CONSTRAINT chk_training_plan_blocks_recovery_measure
    CHECK (recovery_measure IN ('DISTANCE', 'TIME'));

ALTER TABLE training_plan_block_sets ADD COLUMN recovery_m INTEGER;
ALTER TABLE training_plan_block_sets ADD COLUMN recovery_mode VARCHAR(8);
ALTER TABLE training_plan_block_sets ADD CONSTRAINT chk_training_plan_block_sets_recovery_m
    CHECK (recovery_m IS NULL OR recovery_m BETWEEN 1 AND 5000);
ALTER TABLE training_plan_block_sets ADD CONSTRAINT chk_training_plan_block_sets_one_recovery
    CHECK (recovery_s IS NULL OR recovery_m IS NULL);
ALTER TABLE training_plan_block_sets ADD CONSTRAINT chk_training_plan_block_sets_recovery_mode
    CHECK (recovery_mode IS NULL OR recovery_mode IN ('STANDING', 'WALKING', 'JOGGING'));

UPDATE training_plan_block_sets s SET recovery_mode = b.recovery_mode
  FROM training_plan_blocks b
 WHERE s.block_id = b.id AND b.recovery_mode IS NOT NULL AND s.recovery_s IS NOT NULL;

ALTER TABLE workout_blocks ADD COLUMN recovery_m INTEGER;
ALTER TABLE workout_blocks ADD CONSTRAINT chk_workout_blocks_recovery_m
    CHECK (recovery_m IS NULL OR recovery_m BETWEEN 1 AND 5000);

ALTER TABLE workout_block_reps ADD COLUMN plan_recovery_m INTEGER;
ALTER TABLE workout_block_reps ADD CONSTRAINT chk_workout_block_reps_plan_recovery_m
    CHECK (plan_recovery_m IS NULL OR plan_recovery_m BETWEEN 1 AND 5000);
