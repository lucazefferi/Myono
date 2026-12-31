SET LOCAL lock_timeout = '5s';

-- «Voglio ricevere novità e domande sulla beta» (31/12, docs/DECISIONI.md 2026-12-31 (3)): quando l'ha detto, all'iscrizione o
-- da «I tuoi consensi»; vuoto se mai detto o tolto. Facoltativo e separato dagli altri. Se ne va con l'account.
--
-- QUANTO PESA: una colonna vuota, senza valore di partenza: la tabella non si riscrive.

ALTER TABLE users ADD COLUMN news_consent_at TIMESTAMPTZ;
