SET LOCAL lock_timeout = '5s';

-- Un dolore detto passato, con l'ora (docs/DECISIONI.md 2026-11-27). L'atleta, 27/11: alle 16:31 «ho tolto il dolore
-- (polpaccio, lato destro)», e il buongiorno del mattino dopo parlava ancora della «tensione al polpaccio destro». «Passato»
-- cancellava la riga di pain_reports (V143) e non restava niente: una nota o il check-up del giorno prima, letti dopo, lo
-- riportavano come attuale. Ogni coach (chat, buongiorno, buonasera, Home) legge queste righe e sa che quello che e' stato
-- scritto prima di quell'ora e' storia, finche' l'atleta non lo dice di nuovo.
--
-- UNA RIGA PER ZONA E LATO, come pain_reports: al piu' 17 zone per 4 lati. La scrive «passato» (lo 0 del quadro dei dolori,
-- il si' al coach, la X di «Dolori e infortuni») e un infortunio guarito; la cancella un dolore detto di nuovo sulla stessa
-- zona (PainReportRepository.save).
--
-- CHI CANCELLA, E QUANDO: il lavoro notturno, a fette, dopo trenta giorni (NightlyJobs.purgePassedPains): un dolore passato
-- da un mese non ha piu' niente da correggere in un prompt. «Ricomincia da capo» la svuota (AccountResetRepository, con
-- pain_reports), l'account la porta via (CASCADE), e l'export dell'atleta la porta (scripts/export-athlete.sql).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota.

CREATE TABLE pains_passed (
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    area       VARCHAR(16) NOT NULL,
    side       VARCHAR(5) NOT NULL,
    passed_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- La prima volta che questa zona e questo lato sono passati; passed_at si riscrive ogni volta.
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (user_id, area, side),
    CONSTRAINT chk_pains_passed_area CHECK (area IN ('NECK', 'SHOULDER', 'CHEST', 'UPPER_BACK', 'LOWER_BACK',
        'BICEPS', 'TRICEPS', 'ELBOW', 'WRIST', 'CORE', 'HIP', 'GLUTES', 'QUADS', 'HAMSTRINGS', 'KNEE', 'CALF',
        'ANKLE_FOOT')),
    CONSTRAINT chk_pains_passed_side CHECK (side IN ('LEFT', 'RIGHT', 'BOTH', 'NONE'))
);

-- La pulizia della notte cerca per data.
CREATE INDEX idx_pains_passed_passed_at ON pains_passed (passed_at);

-- Ogni riga dice quando e' cambiata, con il trigger di tutte (V104, EveryTableSaysWhenTest).
CREATE TRIGGER trg_pains_passed_updated_at BEFORE UPDATE ON pains_passed
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
