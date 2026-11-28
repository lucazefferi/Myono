SET LOCAL lock_timeout = '5s';

-- Galassia per tutti (Davide, 28/11: «Imposta per tutti tassativamente stile tema di default galassia. E poi il Bento semmai
-- se lo mettono loro»; docs/DECISIONI.md 2026-11-28 (6)). Fino a oggi un account nasceva in Bento, e Galassia si sceglieva
-- dal profilo (V226).
--
-- DUE COSE: il default della colonna, per gli account che nascono da qui; e ogni riga di oggi portata a Galassia, anche chi
-- aveva scelto Bento - «per tutti tassativamente». Chi lo vuole lo rimette dal profilo, accanto alla tavolozza.
--
-- QUANTO PESA: cambiare il default non riscrive la tabella; l'UPDATE tocca le righe che non sono gia' in Galassia, una per
-- account. Niente di personale: un valore uguale per tutti.

ALTER TABLE users
    ALTER COLUMN preferred_style SET DEFAULT 'galassia';

UPDATE users SET preferred_style = 'galassia' WHERE preferred_style <> 'galassia';
