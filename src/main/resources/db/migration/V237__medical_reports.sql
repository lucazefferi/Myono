SET LOCAL lock_timeout = '5s';

-- I referti medici (20/11, Davide e Luca: «una sezione referti uguale a quella delle analisi, ma che permette di caricare foto
-- e screen del referto e memorizza il testo del referto»; «suddivisi per aree come per le schede: ginocchio dx, spalla sx»;
-- «il coach deve SEMPRE tenerne conto»).
--
-- Le foto si leggono e si buttano, come quelle delle analisi: qui arriva solo il TESTO che l'atleta ha controllato e confermato.
-- Mai il nome, il codice fiscale, la data di nascita o l'indirizzo del foglio (le istruzioni di lettura li escludono, e il
-- foglio «Controlla» non li ha): restano i dati clinici.
--
-- Chi cancella: l'account, per cascata; «Ricomincia da zero» (sono cose successe, come le analisi); «Elimina il referto»
-- dalla pagina, uno alla volta; e ritirare il consenso da «I tuoi consensi», che porta via tutto. Restano finché resta
-- l'account: sono la storia clinica dell'atleta. Un atleta carica qualche referto l'anno, e MedicalReportService tiene un
-- tetto di referti e di lunghezza.

-- Il consenso alla lettura dei referti: dati sanitari, articolo 9, chiesto alla prima lettura con la sua casella e tenuto qui con
-- il momento in cui è stato dato. Una riga per atleta; è anche il cancello del salvataggio (MedicalReportRepository.saveUnderConsent).
CREATE TABLE report_consents (
    user_id      UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    granted_at   TIMESTAMPTZ NOT NULL,
    text_version INTEGER NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_report_consents_updated_at BEFORE UPDATE ON report_consents
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Un referto: il nome che l'atleta gli ha dato («RM ginocchio destro»), il tipo, la zona (l'elenco chiuso di BodyArea, nullo
-- per «altro») e il lato, le due date, il centro, il testo, e la spiegazione in parole semplici quando l'atleta l'ha chiesta.
CREATE TABLE medical_reports (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name         VARCHAR(80) NOT NULL,
    kind         VARCHAR(16) NOT NULL,
    area         VARCHAR(16),
    side         VARCHAR(8) NOT NULL DEFAULT 'NONE',
    taken_on     DATE NOT NULL,
    reported_on  DATE,
    center       VARCHAR(80),
    body         TEXT NOT NULL,
    explanation  TEXT,
    explained_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_medical_reports_kind CHECK (kind IN ('MRI', 'ULTRASOUND', 'XRAY', 'CT', 'VISIT', 'OTHER')),
    CONSTRAINT chk_medical_reports_side CHECK (side IN ('LEFT', 'RIGHT', 'BOTH', 'NONE')),
    CONSTRAINT chk_medical_reports_area CHECK (area IS NULL OR area IN ('NECK', 'SHOULDER', 'CHEST', 'UPPER_BACK',
        'LOWER_BACK', 'BICEPS', 'TRICEPS', 'ELBOW', 'WRIST', 'CORE', 'HIP', 'GLUTES', 'QUADS', 'HAMSTRINGS', 'KNEE',
        'CALF', 'ANKLE_FOOT')),
    CONSTRAINT chk_medical_reports_body CHECK (char_length(body) <= 12000),
    CONSTRAINT chk_medical_reports_explanation CHECK (explanation IS NULL OR char_length(explanation) <= 12000)
);

CREATE INDEX idx_medical_reports_user_taken ON medical_reports (user_id, taken_on DESC);

CREATE TRIGGER trg_medical_reports_updated_at BEFORE UPDATE ON medical_reports
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
