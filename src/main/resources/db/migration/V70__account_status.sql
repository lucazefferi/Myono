-- V70__account_status.sql
-- Lo stato di un account, che decide se puo' accedere.
--
-- "Aggiungiamoci una colonna alla tabella user con account status: quando le persone si registrano
-- io a mano andro' a settare la colonna ad Active, in futuro quel Active sara' impostato tramite
-- conferma email."
--
-- SOSTITUISCE LA TABELLA beta_access DI V69, che teneva una lista di indirizzi ammessi prima ancora
-- che esistesse un account. Il verso e' l'opposto e in meglio: chiunque puo' registrarsi, nessuno
-- entra finche' non e' attivato. Una registrazione non e' piu' un rifiuto da spiegare, e' una
-- richiesta che ha gia' lasciato tutto quello che serve.
--
-- E soprattutto e' la stessa colonna che servira' domani. La conferma via email non e' una
-- funzionalita' diversa: e' chi scrive ACTIVE. Oggi lo fa una persona, domani un collegamento
-- cliccato in una casella di posta, e non cambia niente di quello che sta intorno.
--
-- SOSTITUISCE ANCHE LA COLONNA enabled, che diceva la stessa cosa con meno parole - un booleano non
-- distingue "non ha ancora confermato" da "l'abbiamo sospeso", e sono due situazioni con due
-- risposte diverse da dare. Due colonne che decidono la stessa cosa sarebbero due verita' libere di
-- dire il contrario l'una dell'altra.
--
-- GLI ACCOUNT CHE ESISTONO DIVENTANO ACTIVE: erano gia' dentro, e un rilascio non e' un motivo per
-- chiudere fuori qualcuno. I nuovi nascono PENDING, che e' il valore predefinito della colonna.

DROP TABLE IF EXISTS beta_access;

ALTER TABLE users
    ADD COLUMN account_status VARCHAR(16) NOT NULL DEFAULT 'PENDING';

UPDATE users
SET account_status = CASE WHEN enabled THEN 'ACTIVE' ELSE 'SUSPENDED' END;

ALTER TABLE users
    ADD CONSTRAINT users_account_status_known
        CHECK (account_status IN ('PENDING', 'ACTIVE', 'SUSPENDED'));

ALTER TABLE users
    DROP COLUMN enabled;

CREATE INDEX idx_users_account_status ON users (account_status);

COMMENT ON COLUMN users.account_status IS
    'PENDING waiting to be activated, ACTIVE may sign in, SUSPENDED blocked. Matches the AccountStatus enum.';
