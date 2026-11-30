SET LOCAL lock_timeout = '5s';

-- I DOMS come voce loro (30/11, DA-FARE §115 E; docs/DECISIONI.md 2026-11-30 (7)). Luca: «una voce ricavata dalle chat e dal
-- check-up [...] quando qualche utente lo scrive in chat il coach si crea una sua nota [...] le DOMS hanno valenza, ogni giorno
-- scendono di un punto a meno che il check-up non dica diversamente». Fino ad allora c'erano solo quelli del check-up, un
-- livello per tutte le zone per 48 ore, e in chat «ho i DOMS al petto» apriva un dolore: «riprendi quando stai meglio».
--
-- Una riga per atleta e zona del check-up (SorenessArea): il livello da 1 a 5 detto, e il giorno in cui è stato detto. Il
-- livello di oggi lo calcola Java (un punto in meno al giorno, PainAdaptation.Sore). Il check-up le sostituisce tutte; la chat
-- (lo strumento reportDoms) scrive la sua zona.
-- Chi cancella da qui: nessuno, e non serve - al più nove righe per atleta, riscritte sul posto; se ne vanno con l'account
-- (ON DELETE CASCADE). Nessun dato personale nella migrazione. È nell'esportazione dei dati dell'atleta.
CREATE TABLE doms_reports (
    user_id  uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    area     varchar(16) NOT NULL CONSTRAINT ck_doms_reports_area CHECK (area IN ('NECK', 'SHOULDERS', 'BACK', 'CHEST', 'ARMS',
        'CORE', 'GLUTES', 'LEGS', 'CALVES')),
    level    smallint    NOT NULL CONSTRAINT ck_doms_reports_level CHECK (level BETWEEN 1 AND 5),
    rated_on date        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, area)
);

CREATE TRIGGER trg_doms_reports_updated_at BEFORE UPDATE ON doms_reports
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
