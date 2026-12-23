SET LOCAL lock_timeout = '5s';

-- Vetro per tutti (Luca, 23/12: «imposta vetro come tema predefinito [...] se utente cambia tema ovviamente deve rimanere
-- memorizzato»; docs/DECISIONI.md 2026-12-23 (1)). Vetro si scrive 'galassia', il nome che aveva fino al 22/12: il valore non
-- cambia. Dal 16/12 (V294) un account nasceva in Bento.
--
-- DUE COSE, come la V260 e la V294: il default della colonna, per gli account che nascono da qui; e ogni riga in Bento portata a
-- Vetro. Una volta sola: chi dopo rimette Bento dal menu ci resta, perché niente riscrive più quella riga.
--
-- QUANTO PESA: cambiare il default non riscrive la tabella; l'UPDATE tocca le righe in Bento, una per account. Niente di
-- personale: un valore uguale per tutti.

ALTER TABLE users
    ALTER COLUMN preferred_style SET DEFAULT 'galassia';

UPDATE users SET preferred_style = 'galassia' WHERE preferred_style = 'bento';
