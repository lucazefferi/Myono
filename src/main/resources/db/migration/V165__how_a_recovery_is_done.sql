SET LOCAL lock_timeout = '5s';

-- V165__how_a_recovery_is_done.sql
--
-- Come si fa il recupero di un blocco (Luca, 12/10, provando le ripetute dal vivo: «Nei riposi deve dire se sono camminati,
-- fermi o jogging»): da fermo, camminando o di corsa lenta. La scheda teneva solo i secondi del recupero di ogni serie; la
-- pagina dal vivo ora dice come farlo, grande, nel recupero. docs/DECISIONI.md 2026-10-12 (4).
--
-- training_plan_blocks.recovery_mode: STANDING, WALKING o JOGGING, o null quando la scheda non lo dice (tutte le schede di
-- prima, ed e' vero: prima non si diceva). Uno per blocco, non per serie: «6 x 1000, recupero 90'' di corsa lenta» e' una
-- scelta del blocco. Lo scrive solo una scheda di corsa o di trail (TrainingPlanService.parse), come la stazione solo Hyrox.
--
-- Una colonna nullable senza default: su PostgreSQL l'aggiunta tocca solo il catalogo, la tabella non si riscrive. Il CHECK
-- rilegge le righe una volta, tutte nulle: alle misure di oggi millisecondi.
--
-- CHI CANCELLA, E QUANDO: come il blocco, con la scheda (ON DELETE CASCADE), quindi con l'account, il reset o la sua X.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota e un vincolo.

ALTER TABLE training_plan_blocks ADD COLUMN recovery_mode VARCHAR(8);
ALTER TABLE training_plan_blocks ADD CONSTRAINT chk_training_plan_blocks_recovery_mode
    CHECK (recovery_mode IS NULL OR recovery_mode IN ('STANDING', 'WALKING', 'JOGGING'));
