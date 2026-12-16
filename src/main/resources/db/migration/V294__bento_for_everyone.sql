SET LOCAL lock_timeout = '5s';

-- Bento per tutti (Luca, 16/12: «imposta bento come stile predefinito per tutti, chi era galassia viene portato
-- automaticamente a bento»; docs/DECISIONI.md 2026-12-16 (11)). Dal 28/11 (V260) un account nasceva in Galassia; dal 15/12
-- Bento è il Galassia dei mock, e diventa lo stile di partenza.
--
-- DUE COSE, come la V260: il default della colonna, per gli account che nascono da qui; e ogni riga in Galassia portata a
-- Bento. Galassia resta una scelta del profilo, accanto alla tavolozza.
--
-- QUANTO PESA: cambiare il default non riscrive la tabella; l'UPDATE tocca le righe in Galassia, una per account. Niente di
-- personale: un valore uguale per tutti.

ALTER TABLE users
    ALTER COLUMN preferred_style SET DEFAULT 'bento';

UPDATE users SET preferred_style = 'bento' WHERE preferred_style = 'galassia';
