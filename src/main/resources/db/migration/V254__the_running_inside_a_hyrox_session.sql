SET LOCAL lock_timeout = '5s';

-- I chilometri di corsa dentro una seduta di Hyrox presa dal catalogo (25/11, Luca: «Allenamento hyrox se ci sono km di
-- corsa deve contarli»; DECISIONI 2026-11-25 (8)). distance_km conta la corsa e i metri delle stazioni, come ha chiesto
-- Luca per i chilometri di una scheda; questa colonna solo la corsa, che fatta la seduta conta nei chilometri di corsa
-- della settimana (WeekProgressRepository.since). Prima una seduta di Hyrox non ne dava nessuno alla corsa.
--
-- Chi cancella da qui: niente cresce - una colonna sulla riga della seduta, che se ne va con lei. Nullabile, nessun
-- riempimento: le sedute già scritte la prendono alla prossima riscrittura del piano. L'applicazione di prima non la
-- conosce e non la scrive.
ALTER TABLE planned_sessions ADD COLUMN run_km NUMERIC(5,1);
ALTER TABLE planned_sessions ADD CONSTRAINT chk_planned_run_km CHECK (run_km IS NULL OR run_km BETWEEN 0.1 AND 500);
