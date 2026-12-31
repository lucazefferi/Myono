SET LOCAL lock_timeout = '5s';

-- Chi si iscrive entra subito, fino a dieci al giorno (31/12, docs/DECISIONI.md 2026-12-31).
--
-- signup_days: quanti account si sono attivati da soli, giorno per giorno (il giorno di Roma). Il posto si prende nella stessa
-- transazione che crea l'account: due iscrizioni insieme non passano il tetto, e un account eliminato non ridà il posto.
-- CHI CANCELLA: nessuno, di proposito. È una riga al giorno, 365 all'anno, un numero e nessun dato di una persona.
--
-- users.users_seen_until: fin dove un admin ha detto «OK, li ho visti» sui nuovi utenti, uno per admin. Parte da adesso: chi
-- c'è già non è un nuovo utente. users.signup_phone: il telefono detto all'iscrizione, per mandare l'app giusta; vuoto per
-- chi c'era già. Tutte e due se ne vanno con l'account.
--
-- QUANTO PESA: now() è uguale per tutta l'istruzione, quindi il valore di partenza non riscrive la tabella.

CREATE TABLE signup_days (
    day       DATE PRIMARY KEY,
    activated INTEGER NOT NULL CHECK (activated >= 0)
);

ALTER TABLE users
    ADD COLUMN users_seen_until TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN signup_phone VARCHAR(10);

ALTER TABLE users
    ADD CONSTRAINT chk_users_signup_phone CHECK (signup_phone IN ('IPHONE', 'ANDROID'));
