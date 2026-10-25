SET LOCAL lock_timeout = '5s';

-- Le analisi del sangue (25/10, Luca: «L'utente deve poter caricare o scattare foto o screenshot delle analisi [...]
-- L'applicazione deve capire i valori, memorizzarli [...] creare uno storico per ogni singolo valore analizzato e
-- metterlo a grafico»).
--
-- Le foto si leggono e si buttano, come quelle dei pasti e delle schede: qui arrivano solo i valori che l'atleta ha
-- controllato e confermato. Niente immagine, niente testo del referto.
--
-- Chi cancella: l'account, per cascata; «Ricomincia da zero» (sono cose successe, come le pesate); «Elimina il
-- referto» dalla pagina, un prelievo alla volta; e ritirare il consenso da «I tuoi consensi», che porta via tutto.
-- Restano finché resta l'account: sono la storia dell'atleta, e il grafico serve proprio sugli anni. Un atleta
-- carica qualche referto l'anno, al più ottanta valori l'uno (LabService.MAX_VALUES).

-- Il consenso alla lettura delle analisi: dati sanitari, articolo 9, chiesto alla prima lettura con la sua casella e
-- tenuto qui con il momento in cui è stato dato. Una riga per atleta. È anche il cancello del salvataggio
-- (LabRepository.saveUnderConsent): chi ritira o ricomincia da zero la cancella per prima, e un salvataggio a metà
-- finisce prima o non scrive niente.
--
-- coach_off_at: l'atleta ha spento «Analisi al coach» in «I tuoi consensi»; nullo, i valori arrivano al coach.
CREATE TABLE lab_consents (
    user_id       UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    granted_at    TIMESTAMPTZ NOT NULL,
    text_version  INTEGER NOT NULL,
    coach_off_at  TIMESTAMPTZ,
    last_saved_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_lab_consents_updated_at BEFORE UPDATE ON lab_consents
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Un referto: il prelievo di un giorno, con il nome che l'atleta gli ha dato («Check-up autunno»; il foglio propone
-- «Analisi del» e la data) e il laboratorio quando il foglio lo dice. È la voce della pagina «Le tue analisi».
CREATE TABLE lab_reports (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name       VARCHAR(80) NOT NULL,
    taken_on   DATE NOT NULL,
    lab        VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_lab_reports_user_taken ON lab_reports (user_id, taken_on);

CREATE TRIGGER trg_lab_reports_updated_at BEFORE UPDATE ON lab_reports
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Un valore di un referto.
--
-- analyte: la chiave che tiene insieme lo stesso esame fra un referto e l'altro («Ferritina», «FERRITINA SIERICA» e
-- «Ferritin» sono ferritin): una del catalogo (LabAnalyte), o «x-» e il nome ridotto per un esame che il catalogo non
-- ha. name: il nome come l'atleta l'ha confermato. ref_low e ref_high: il riferimento del laboratorio, quando c'è, anche
-- uno solo dei due («< 200»).
CREATE TABLE lab_values (
    id         UUID PRIMARY KEY,
    report_id  UUID NOT NULL REFERENCES lab_reports(id) ON DELETE CASCADE,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    analyte    VARCHAR(48) NOT NULL,
    name       VARCHAR(80) NOT NULL,
    value      NUMERIC(12, 4) NOT NULL,
    unit       VARCHAR(24),
    ref_low    NUMERIC(12, 4),
    ref_high   NUMERIC(12, 4),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_lab_values_user_analyte ON lab_values (user_id, analyte);
CREATE INDEX idx_lab_values_report ON lab_values (report_id);

CREATE TRIGGER trg_lab_values_updated_at BEFORE UPDATE ON lab_values
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
