SET LOCAL lock_timeout = '5s';

-- La sagoma della Home ricorda il disegno su cui l'atleta l'ha lasciata (Luca, 24/12: «Metti uno switch 2D/HD che memorizza
-- come lo ha lasciato utente e rimane così, default 2D»; docs/DECISIONI.md 2026-12-24 (13)). FALSE è la sagoma piatta (2D),
-- TRUE quella anatomica (HD). Sull'account e non nel telefono, come la tavolozza e lo stile: la scelta segue l'atleta sugli
-- altri dispositivi.
--
-- QUANTO PESA: una colonna con un valore fisso di partenza non riscrive la tabella. Niente di personale: un valore uguale
-- per tutti finché l'atleta non tocca l'interruttore.

ALTER TABLE users
    ADD COLUMN anatomical_figure BOOLEAN NOT NULL DEFAULT FALSE;
