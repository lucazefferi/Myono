SET LOCAL lock_timeout = '5s';

-- Tre piani e la prova (docs/DECISIONI.md 2026-11-21 (6) e (8), 2026-11-22 (6); lotto 3 di DA-FARE §97).
--
-- Fino a qui users.plan diceva solo chi paga e chi no, FREE o PAID (V73), perché i piani non erano decisi. Ora lo sono:
-- Gratuito, Pro e Premium. PAID diventa PRO, la scelta di Luca del 22/11 (in produzione sono tutti FREE, quindi l'UPDATE
-- non tocca nessuno, ed è qui per chi l'avesse scritto a mano). Il CHECK tiene fuori tutto il resto, come prima, e
-- VARCHAR(10) basta a PREMIUM.
--
-- Quattro colonne nuove, tutte della riga dell'account, che se ne vanno con lui:
-- - plan_since: il giorno da cui parte il mese di Pro e Premium (la (6), punto 4). Nullo finché un admin non assegna il
--   piano dalla pagina «Utenti», o un comando SQL lo scrive con il piano; un giorno lo scriveranno i pagamenti.
-- - trial_ends_at: quando finisce la prova di 14 giorni di Premium. Nullo vuol dire nessuna prova, né in corso né fatta.
-- - trial_owed: la prova spetta ma non è ancora partita. Parte all'attivazione, non all'iscrizione (la (6), punto 3): la
--   scrive AthletePlans alla prima lettura del piano di un account attivo, con un UPDATE solo che la toglie da qui.
--   Il DEFAULT false vuol dire che GLI ISCRITTI DI OGGI NON LA RICEVONO, per decisione di Luca: i tester li mette un admin
--   sul Premium. Un account nuovo la riceve perché l'entità UserAccount nasce con trial_owed = true.
-- - admin_lives_plan: vale solo per un admin (ADMIN_ACCOUNTS). False è «Senza limiti», la scelta di partenza; true è
--   l'admin che vive il piano salvato in plan, con i suoi tetti, per provarlo (la (8), regola 9).
--
-- Nessun calcolo e nessun indice: si leggono per id, con la riga. Le tre colonne con un default si aggiungono senza
-- riscrivere la tabella (PostgreSQL 11 e oltre), quindi la migrazione è breve anche con la tabella piena.
-- Nessun dato personale qui dentro, come in ogni migrazione di questo progetto.
ALTER TABLE users DROP CONSTRAINT IF EXISTS chk_users_plan;

UPDATE users SET plan = 'PRO' WHERE plan = 'PAID';

ALTER TABLE users
    ADD CONSTRAINT chk_users_plan CHECK (plan IN ('FREE', 'PRO', 'PREMIUM'));

ALTER TABLE users
    ADD COLUMN plan_since TIMESTAMPTZ,
    ADD COLUMN trial_ends_at TIMESTAMPTZ,
    ADD COLUMN trial_owed BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN admin_lives_plan BOOLEAN NOT NULL DEFAULT false;
