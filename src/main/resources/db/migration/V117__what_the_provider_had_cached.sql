-- Quanti token in ingresso il fornitore aveva gia' in cache, per ogni chiamata (contesto del coach,
-- passo 1, 25/09).
--
-- Il fornitore fa pagare la meta' la parte iniziale di una richiesta uguale a una recente, e lo dice
-- in ogni risposta. Il registro teneva i token in ingresso e in uscita, non questi: non si poteva
-- sapere quanto della spesa era gia' scontata, ne' se riordinare il prompt serviva. La scrive
-- AiBudgetGuard.recordSpend insieme alle altre due.
--
-- Vuota quando la risposta non lo dice, e per le righe di prima: zero sarebbe un'affermazione.
-- Chi cancella: nessuno di nuovo, la riga e' quella di ai_calls, che NightlyJobs.purgeOldAiCalls
-- toglie gia'. Nullable e senza default: un cambio del solo catalogo, niente riscrittura.
SET LOCAL lock_timeout = '5s';

ALTER TABLE ai_calls ADD COLUMN cached_input_tokens INTEGER;
