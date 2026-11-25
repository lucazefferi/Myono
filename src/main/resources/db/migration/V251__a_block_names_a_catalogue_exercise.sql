SET LOCAL lock_timeout = '5s';

-- Un blocco di una scheda nomina un esercizio del catalogo (24/11, docs/lavoro/DA-FARE.md §108, lotto 2; DECISIONI
-- 2026-11-24 (7)). Fino a qui un blocco nominava una stazione di Hyrox o niente: un WOD di CrossFit - «21 thruster, 21
-- trazioni» - non aveva dove scrivere il movimento, se non nel campo «Passo» insieme al carico.
--
-- catalog_id è l'id del catalogo degli esercizi, lo stesso degli esercizi della palestra (V139): un nome solo per lo
-- stesso esercizio, nella scheda di palestra e nel WOD. Il nome non si copia: la pagina lo chiede al catalogo, nella
-- lingua dell'atleta. Anche sul blocco della seduta, copiato dalla scheda a «Esegui» come la stazione (V154): la seduta
-- resta quella che era anche se poi la scheda cambia.
--
-- La stazione e l'esercizio non stanno insieme: una stazione di Hyrox è già un esercizio, e un blocco con tutti e due
-- avrebbe due nomi. Lo dice il CHECK, e lo fa rispettare il servizio (TrainingPlanService).
--
-- Chi cancella da qui: niente cresce - una colonna su righe che c'erano già, che se ne vanno con la scheda e con la
-- seduta (CASCADE che c'è già). Il catalogo non perde righe (V138: un esercizio tolto si segna retired), quindi la chiave
-- esterna non ha un ON DELETE. L'unica volta che ne ha perse, V228, ha prima spostato le righe che le citavano: una
-- migrazione così da oggi sposta anche queste due colonne, o la chiave la ferma.
-- Nullabile, nessun riempimento: i blocchi di prima restano come sono, e l'applicazione di prima, che la colonna non la
-- conosce, durante il deploy scrive i suoi blocchi senza.
--
-- Quanto pesa: ADD COLUMN senza valore è solo catalogo; la chiave esterna e il CHECK leggono due tabelle da qualche
-- migliaio di righe, una riga per blocco. Gli indici sono parziali, e nascono vuoti.
ALTER TABLE training_plan_blocks ADD COLUMN catalog_id VARCHAR(80) REFERENCES exercise_catalog;
ALTER TABLE training_plan_blocks
    ADD CONSTRAINT chk_training_plan_blocks_one_name CHECK (station IS NULL OR catalog_id IS NULL);

ALTER TABLE workout_blocks ADD COLUMN catalog_id VARCHAR(80) REFERENCES exercise_catalog;
ALTER TABLE workout_blocks
    ADD CONSTRAINT chk_workout_blocks_one_name CHECK (station IS NULL OR catalog_id IS NULL);

-- Ogni chiave esterna con il suo indice (EveryForeignKeyIsIndexedTest): parziali, perché quasi tutti i blocchi non
-- nominano un esercizio.
CREATE INDEX ix_training_plan_blocks_catalog ON training_plan_blocks (catalog_id) WHERE catalog_id IS NOT NULL;
CREATE INDEX ix_workout_blocks_catalog ON workout_blocks (catalog_id) WHERE catalog_id IS NOT NULL;
