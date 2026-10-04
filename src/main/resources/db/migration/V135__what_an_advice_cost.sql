SET LOCAL lock_timeout = '5s';

-- Quanti token è costata la scrittura del commento di una carta della home (04/10, Luca: «ad ogni azione
-- compiuta da ai devi mostrare quanti token sono stati consumati a schermo», per tutti, «a scopo di debug
-- per ora»). La pagina lo scrive accanto all'ora del commento finché APP_AI_SHOW_TOKENS non lo spegne. Tutte
-- le chiamate della scrittura: il commento, il secondo controllo, l'eventuale riscrittura.
--
-- Una colonna sul commento e non una lettura del registro ai_calls: nessuna riga del registro dice di quale
-- carta era, e il registro si svuota a novanta giorni mentre un commento può restare sulla carta di più.
--
-- Chi cancella da qui: nessuno a parte - un numero sulla riga del commento, riscritto con lui a ogni
-- scrittura, che se ne va con l'account. Una colonna nulla senza default: niente riscrittura della tabella, e
-- nulla sui commenti scritti prima.
ALTER TABLE dashboard_comments ADD COLUMN tokens_used INTEGER;
