SET LOCAL lock_timeout = '5s';

-- La guida alla prima Home, che porta a fare il primo piano (28/12, docs/DECISIONI.md, «Entrare e avere un piano: due schermate e due
-- domande»). L'ingresso non chiede più il piano: lo chiede la Home.
--
-- plan_guide: FIRST da fare, AGAIN gia' fatta ma il piano non e' nato (torna, e si puo' lasciare), DONE finita. Vuota per chi e'
-- entrato prima di oggi: non la vede mai.
--
-- Se ne va con l'account, e «Ricomincia da zero» la svuota (AccountResetRepository). Niente di personale: uno stato. Una colonna
-- nuova senza un valore: su una tabella piena non riscrive le righe.

ALTER TABLE users ADD COLUMN plan_guide VARCHAR(16);
ALTER TABLE users ADD CONSTRAINT chk_users_plan_guide CHECK (plan_guide IN ('FIRST', 'AGAIN', 'DONE'));
