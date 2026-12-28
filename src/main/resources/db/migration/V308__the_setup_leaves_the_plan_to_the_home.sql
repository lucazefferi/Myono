SET LOCAL lock_timeout = '5s';

-- L'ingresso senza il piano di allenamento, e la guida alla prima Home (28/12, docs/DECISIONI.md, «L'ingresso è di quattro schermate»).
--
-- onboarding_step: la schermata dell'ingresso a cui l'atleta e' arrivato («sports»), scritta a ogni «Continua» e a ogni
-- «Salta». Chi chiude l'app a meta' la riapre li'; fino a ieri tornava alla prima domanda senza risposta.
--
-- plan_guide: la guida che alla prima Home porta a «Nuovo piano». FIRST da fare, AGAIN gia' fatta ma il piano non e' nato
-- (torna, e si puo' lasciare), DONE finita. Vuota per chi e' entrato prima di oggi: non la vede mai.
--
-- Tutte e due se ne vanno con l'account, e «Ricomincia da zero» le svuota (AccountResetRepository). Niente di personale:
-- il nome di una schermata e uno stato. Due colonne nuove senza un valore: su una tabella piena non riscrivono le righe.

ALTER TABLE users ADD COLUMN onboarding_step VARCHAR(16);
ALTER TABLE users ADD COLUMN plan_guide VARCHAR(16);
ALTER TABLE users ADD CONSTRAINT chk_users_plan_guide CHECK (plan_guide IN ('FIRST', 'AGAIN', 'DONE'));
