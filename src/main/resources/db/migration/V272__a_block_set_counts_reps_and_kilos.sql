SET LOCAL lock_timeout = '5s';

-- Le ripetizioni e i chili di una serie di un blocco (03/12, Luca su una scheda di Hyrox scritta da Myono: «tratta ogni
-- blocco come corsa quindi [...] c'è sempre distanza rec ecc, non imposta da solo rep kg e recupero»; docs/DECISIONI.md
-- 2026-12-03 (8)).
--
-- Perché due colonne: una serie di un blocco conosceva i metri o il tempo, il passo come testo e il recupero (V157, V179),
-- cioè una ripetuta di corsa. Le stazioni di Hyrox e i movimenti di un WOD si contano a ripetizioni e si caricano a chili,
-- e fino a oggi «50 × 6 kg» stava scritto nel testo del passo: non si cambiava come un numero, e la seduta non lo leggeva.
-- Le misure sono quelle della palestra (training_plan_sets): ripetizioni intere, chili come il carico di una serie.
--
-- E la copia nella seduta (workout_block_reps.plan_*), come gli altri numeri del piano di una serie: scritta a «Esegui»,
-- mai cambiata dopo.
--
-- Chi cancella da qui: nessuno a parte. Sono colonne di righe che sono già la storia dell'atleta (la scheda e le sue
-- sedute): se ne vanno con la riga, con la scheda, con l'account (ON DELETE CASCADE già sulle tabelle).
ALTER TABLE training_plan_block_sets
    ADD COLUMN reps smallint,
    ADD COLUMN weight_kg numeric(6, 2),
    ADD CONSTRAINT chk_training_plan_block_sets_reps CHECK (reps IS NULL OR reps BETWEEN 1 AND 999),
    ADD CONSTRAINT chk_training_plan_block_sets_weight CHECK (weight_kg IS NULL OR weight_kg BETWEEN 0 AND 1000);

ALTER TABLE workout_block_reps
    ADD COLUMN plan_reps smallint,
    ADD COLUMN plan_weight_kg numeric(6, 2),
    ADD CONSTRAINT chk_workout_block_reps_plan_reps CHECK (plan_reps IS NULL OR plan_reps BETWEEN 1 AND 999),
    ADD CONSTRAINT chk_workout_block_reps_plan_weight CHECK (plan_weight_kg IS NULL OR plan_weight_kg BETWEEN 0 AND 1000);
