SET LOCAL lock_timeout = '5s';

-- Una scheda di un piano può avere il suo giorno (29/12, docs/DECISIONI.md, «Chi divide la settimana?»): chi scrive «lunedì la scheda
-- A» la trovava in un altro giorno, perché il piano sapeva quali schede usare e non quando.
--
-- weekday: 1 lunedì, 7 domenica; vuoto, il giorno lo sceglie Myono, com'è per tutte le righe di prima di oggi. La stessa scheda può
-- stare in due giorni, quindi l'unicità passa da (piano, scheda) a (piano, scheda, giorno).
--
-- Va via con la sua riga: con il piano, con la scheda, con l'account. Una colonna vuota non riscrive la tabella, che ha poche righe
-- per atleta.

ALTER TABLE macro_cycle_cards ADD COLUMN weekday SMALLINT;
ALTER TABLE macro_cycle_cards ADD CONSTRAINT chk_macro_cycle_cards_weekday CHECK (weekday BETWEEN 1 AND 7);
ALTER TABLE macro_cycle_cards DROP CONSTRAINT uq_macro_cycle_cards_plan_once;
CREATE UNIQUE INDEX uq_macro_cycle_cards_plan_day ON macro_cycle_cards (cycle_id, plan_id, COALESCE(weekday, 0));
