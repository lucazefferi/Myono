SET LOCAL lock_timeout = '5s';

-- «Ricomincia da zero» lascia la sua ora (25/12, audit F-04; docs/DECISIONI.md 2026-12-25 (8)). Una risposta del modello
-- chiesta prima di quell'ora e arrivata dopo parla di dati cancellati: AiBudgetGuard la rifiuta, e non diventa una nota, un
-- riquadro o un messaggio nell'account appena svuotato. Vuota per chi non ha mai ricominciato.
--
-- QUANTO PESA: una colonna senza valore non riscrive la tabella. Niente di personale.

ALTER TABLE users
    ADD COLUMN data_reset_at TIMESTAMPTZ;
