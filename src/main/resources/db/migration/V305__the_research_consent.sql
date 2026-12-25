SET LOCAL lock_timeout = '5s';

-- Il consenso alle analisi (25/12, docs/DECISIONI.md 2026-12-25 (9)): con il sì dell'atleta il team di Myono studia come sono
-- andati i suoi piani, senza il suo nome, per correggere le regole con cui si scrivono. research_consent_at è quando l'ha
-- acceso, vuoto se non l'ha mai acceso o l'ha spento; research_answered_at è l'ultima volta che ha risposto, dal pop-up della
-- Home o dall'interruttore: vuoto, la Home glielo chiede una volta.
--
-- QUANTO PESA: due colonne senza valore non riscrivono la tabella. Niente di personale.

ALTER TABLE users
    ADD COLUMN research_consent_at TIMESTAMPTZ,
    ADD COLUMN research_answered_at TIMESTAMPTZ;
