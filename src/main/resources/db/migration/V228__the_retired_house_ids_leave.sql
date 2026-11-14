SET LOCAL lock_timeout = '5s';

-- V228__the_retired_house_ids_leave.sql
--
-- I 35 id di prima degli esercizi di casa se ne vanno dal catalogo (Luca, 14/11: «non deve più apparire, deve essere solo
-- Myono», e sulla regola di V138 che un id pubblicato non si cancella: «Sì, cancellali»). Dal 12/11 (V225) erano ritirati, con
-- accanto i gemelli own_…; portavano il nome che l'app aveva fino al 09/11. docs/DECISIONI.md 2026-11-14 (2).
--
-- L'ECCEZIONE A V138 E' QUESTA SOLA: un id pubblicato serve a chi lo cita ancora, e qui non lo cita piu' nessuno. Le due
-- UPDATE spostano sul gemello quello che fosse rimasto (V225 e i due avvii dopo dicevano zero righe), poi le righe vanno.
-- Il file del catalogo non le ha piu', e ExerciseCatalogLoader, che gira dopo Flyway, non le rimette.
--
-- DURANTE IL RILASCIO l'istanza di prima non scrive questi id: dal 12/11 propone solo i gemelli, e un esercizio ritirato non
-- si sceglie da nessuna lista. Una scrittura con un id tolto fallirebbe sulla chiave esterna, e nessuna parte lo fa.
--
-- QUANTO PESA: 35 righe del catalogo, e le due UPDATE trovano le righe con i due indici parziali su catalog_id (V139).
-- NESSUN DATO PERSONALE: solo id del catalogo.
UPDATE training_plan_exercises
   SET catalog_id = 'own_' || substr(catalog_id, 7)
 WHERE catalog_id LIKE 'hybrx\_%';

UPDATE workout_exercise_notes
   SET catalog_id = 'own_' || substr(catalog_id, 7)
 WHERE catalog_id LIKE 'hybrx\_%';

DELETE FROM exercise_catalog
 WHERE id LIKE 'hybrx\_%';
