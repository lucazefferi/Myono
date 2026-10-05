SET LOCAL lock_timeout = '5s';

-- V143__pain_reports.sql
--
-- Un dolore che l'atleta ha detto alla chat, e quanto fa male adesso.
--
-- CHIESTO COSI' (Luca, 05/10): quando l'atleta dice che qualcosa gli fa male, il coach guarda le sedute dei prossimi
-- sette giorni e, se la zona c'entra, propone di ridurle o di toglierle. Il numero (da 1 a 10) lo chiede il server con
-- dei bottoni, la zona e il lato li capisce il modello dalle parole. Serve una riga perche' la proposta legge il dolore
-- di prima: un secondo «mi fa male» nella stessa fascia non riduce di nuovo una settimana gia' ridotta.
--
-- PERCHE' NON athlete_injuries. Un dolore di ieri non e' un infortunio: la pagina degli infortuni, il blocco del prompt
-- e il tetto di dieci aperti lo leggerebbero come tale. Dopo sette giorni il coach proporra' di segnarlo come
-- infortunio (DA-FARE), e li' finisce questa riga. E nemmeno daily_check_ins: e' una riga per giorno, con sonno e
-- stanchezza obbligatori, e un dolore detto in chat non e' un check-up.
--
-- UNA RIGA PER ZONA E LATO, e niente data di fine: «passato» (o 0) la cancella. Al piu' 17 zone per 4 lati, 68 righe
-- per atleta.
--
-- RETENTION: finche' il dolore e' aperto. La cancellano «passato», lo 0, la promozione a infortunio, il reset
-- (AccountResetRepository) e l'account (CASCADE). Nessun lavoro notturno.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota.

CREATE TABLE pain_reports (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    area        VARCHAR(16) NOT NULL,
    side        VARCHAR(5) NOT NULL,
    -- Lo 0 non si scrive: vuol dire passato, e la riga se ne va.
    intensity   SMALLINT NOT NULL,
    -- Il primo giorno in cui l'ha detto, tenuto quando il numero cambia: e' il conto dei sette giorni.
    started_on  DATE NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_pain_reports_area CHECK (area IN ('NECK', 'SHOULDER', 'CHEST', 'UPPER_BACK', 'LOWER_BACK',
        'BICEPS', 'TRICEPS', 'ELBOW', 'WRIST', 'CORE', 'HIP', 'GLUTES', 'QUADS', 'HAMSTRINGS', 'KNEE', 'CALF',
        'ANKLE_FOOT')),
    CONSTRAINT chk_pain_reports_side CHECK (side IN ('LEFT', 'RIGHT', 'BOTH', 'NONE')),
    CONSTRAINT chk_pain_reports_intensity CHECK (intensity BETWEEN 1 AND 10),
    -- Una riga per zona e lato: la scrittura e' un INSERT ... ON CONFLICT su questa chiave. Comincia con user_id,
    -- quindi e' anche l'indice della chiave esterna (EveryForeignKeyIsIndexedTest) e della lettura del prompt.
    CONSTRAINT uq_pain_reports_area UNIQUE (user_id, area, side)
);

-- Ogni riga dice quando e' cambiata, con il trigger di tutte (V104, EveryTableSaysWhenTest).
CREATE TRIGGER trg_pain_reports_updated_at BEFORE UPDATE ON pain_reports
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE pain_reports IS
    'I dolori detti alla chat, uno per zona e lato, finche'' non sono passati: il coach adatta le sedute.';
