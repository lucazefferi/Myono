SET LOCAL lock_timeout = '5s';

-- Una scheda sa da quale allenamento del catalogo il piano l'ha scritta (24/11, docs/lavoro/DA-FARE.md §104, lotto 4;
-- DECISIONI 2026-11-24 (5)). Da oggi una seduta di Hyrox o di CrossFit di un piano è un allenamento del catalogo con la
-- sua scheda, e la stessa seduta torna più volte in un piano e in quello dopo: senza questo segno ogni riscrittura del
-- piano scriverebbe un'altra scheda uguale, fino al tetto delle schede dell'atleta.
--
-- from_workout è «<id dell'allenamento>:<livello>» («hyrox_run_wall_balls:INTERMEDIATE»): l'id è la chiave stabile del
-- file catalogo/allenamenti.json, non una chiave esterna, perché il catalogo degli allenamenti non sta nel database. Si
-- riconosce da qui e non dal nome, che l'atleta può cambiare - come la scheda del test di forza (strength_test, V211).
--
-- Chi cancella da qui: niente cresce - una colonna su righe che c'erano già, che se ne vanno con la scheda. Nullabile,
-- nessun riempimento: le schede di prima restano come sono, e l'applicazione di prima non la conosce e non la scrive.
--
-- L'indice è parziale: quasi nessuna scheda viene dal catalogo, e chi le cerca le cerca per atleta.
ALTER TABLE training_plans ADD COLUMN from_workout VARCHAR(80);

CREATE INDEX ix_training_plans_from_workout ON training_plans (user_id, from_workout) WHERE from_workout IS NOT NULL;
