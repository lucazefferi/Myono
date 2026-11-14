SET LOCAL lock_timeout = '5s';

-- V230__the_old_writer_column_leaves.sql
--
-- Il secondo rilascio di V229 (Luca, 14/11: «Vai con il secondo rilascio»). V229 aveva aperto myono_wrote su training_plans e
-- macro_cycle_cards, con un trigger che la teneva in pari con la colonna di prima finché l'istanza di prima serviva le pagine.
-- V229 è in produzione dal 14/11 (deploy SUCCESS, v1.13.27), il codice legge e scrive solo myono_wrote: qui se ne vanno il
-- trigger, la sua funzione e la colonna di prima, che portava il nome che l'app aveva fino al 09/11. docs/DECISIONI.md
-- 2026-11-14 (2), src/main/resources/db/CLAUDE.md («si toglie nel rilascio DOPO quello che smette di leggerla»).
--
-- DURANTE IL RILASCIO l'istanza di prima è la v1.13.27, che non nomina la colonna di prima in nessuna query: niente errori.
-- QUANTO PESA: un DROP COLUMN non riscrive la tabella. NESSUN DATO PERSONALE: si toglie una copia di myono_wrote.
DROP TRIGGER training_plans_who_wrote ON training_plans;
DROP TRIGGER macro_cycle_cards_who_wrote ON macro_cycle_cards;
DROP FUNCTION keep_who_wrote_in_step();

ALTER TABLE training_plans DROP COLUMN hybrx_wrote;
ALTER TABLE macro_cycle_cards DROP COLUMN hybrx_wrote;
