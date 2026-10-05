SET LOCAL lock_timeout = '5s';
-- Due indici costruiti su workout_exercise_notes, una riga per esercizio di ogni seduta: piu' dei 30 secondi di ogni
-- connessione quando la tabella e' grande, e una migrazione fallita e' un'applicazione che non parte.
SET LOCAL statement_timeout = '10min';

-- Un esercizio della scheda sa a quale esercizio del catalogo corrisponde (04/10, lotto 1b di
-- docs/lavoro/CATALOGO-ESERCIZI.md §7). Fino a qui era solo il nome scritto: «Panca piana» in una scheda e
-- «Bench press» in un'altra erano due esercizi, nello storico e nei record.
--
-- catalog_id lo scrive CatalogLink, una regola sola per tutte le strade: l'id scelto dalla lista quando il nome
-- e' uno dei suoi due (CHOICE), altrimenti un sinonimo univoco del catalogo (ALIAS), altrimenti niente - il nome
-- resta dell'atleta, un esercizio a se'. ATHLETE e' l'atleta che collega o scollega da se' (lotto 5). Un nome
-- libero non lo collega il modello: deciso da Luca il 05/10, e MODEL tolto prima che la migrazione arrivasse in
-- produzione. Il nome resta la colonna name: il collegamento non lo riscrive mai.
--
-- Anche sulla seduta, perche' i record della palestra si leggono da li' (GymRecordRepository.bestLifts) e un
-- esercizio aggiunto in palestra non ha una riga della scheda. Sulla seduta vale finche' l'esercizio non e'
-- sostituito: un esercizio sostituito con uno piu' leggero (replaced_from) tiene l'id di quello della scheda, e
-- chi lo legge lo guarda solo con replaced_from IS NULL, come countsForThePlan.
--
-- Chi cancella da qui: niente cresce - due colonne su righe che c'erano gia', che se ne vanno con la scheda e
-- con la seduta (CASCADE che c'e' gia'). Il catalogo non perde mai una riga (V138), quindi la chiave esterna non
-- ha un ON DELETE: nessuno la fa scattare. Nullabili, nessun riempimento: le schede di prima restano come sono.
ALTER TABLE training_plan_exercises ADD COLUMN catalog_id VARCHAR(80) REFERENCES exercise_catalog;
ALTER TABLE training_plan_exercises ADD COLUMN catalog_linked_by VARCHAR(10);
ALTER TABLE training_plan_exercises
    ADD CONSTRAINT chk_training_plan_exercises_linked_by
        CHECK (catalog_linked_by IN ('CHOICE', 'ALIAS', 'ATHLETE'));
-- Un id e chi l'ha scritto vanno insieme; l'unico «chi» senza id e' l'atleta che ha detto «nessuno di questi»
-- (Scollega, lotto 5): senza quel segno il riempimento con i sinonimi ricollegherebbe a ogni avvio quello che lui
-- ha scollegato.
ALTER TABLE training_plan_exercises
    ADD CONSTRAINT chk_training_plan_exercises_link_whole
        CHECK ((catalog_id IS NOT NULL AND catalog_linked_by IS NOT NULL)
            OR (catalog_id IS NULL AND (catalog_linked_by IS NULL OR catalog_linked_by = 'ATHLETE')));

ALTER TABLE workout_exercise_notes ADD COLUMN catalog_id VARCHAR(80) REFERENCES exercise_catalog;

-- Ogni chiave esterna con il suo indice (EveryForeignKeyIsIndexedTest): parziali, perche' le righe di prima e i
-- nomi liberi restano nulli.
CREATE INDEX ix_training_plan_exercises_catalog ON training_plan_exercises (catalog_id) WHERE catalog_id IS NOT NULL;
CREATE INDEX ix_workout_exercise_notes_catalog ON workout_exercise_notes (catalog_id) WHERE catalog_id IS NOT NULL;
