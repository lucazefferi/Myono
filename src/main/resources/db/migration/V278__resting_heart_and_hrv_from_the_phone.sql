SET LOCAL lock_timeout = '5s';

-- V278__resting_heart_and_hrv_from_the_phone.sql
--
-- Il battito a riposo e la HRV di ogni giorno, letti dal telefono (09/12, Luca: «fai hrv e battito riposo»; la fase E di
-- docs/lavoro/SETTIMANA-ADATTIVA.md). Un numero per giorno solare e per valore, la media che il telefono calcola: nessun
-- campione, nessun dispositivo.
--
-- La HRV non e' la stessa misura nei due magazzini: Salute dell'iPhone la da' come SDNN, Health Connect come RMSSD. Il
-- fornitore e' nella chiave, ed e' lui a dire quale delle due e'; chi le legge non le confronta fra fornitori.
--
-- Chi cancella da qui: l'account (CASCADE), «Elimina i dati importati» (PhoneImports) e il reset; e la notte, dopo dodici
-- mesi come passi e sonno (HealthHeartService.purgeOld).
CREATE TABLE health_heart_days (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider VARCHAR(20) NOT NULL CHECK (provider IN ('HEALTHKIT', 'HEALTH_CONNECT')),
    day DATE NOT NULL,
    time_zone VARCHAR(64) NOT NULL,
    resting_bpm SMALLINT CHECK (resting_bpm BETWEEN 25 AND 130),
    hrv_ms SMALLINT CHECK (hrv_ms BETWEEN 1 AND 300),
    observed_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, provider, day),
    CHECK (resting_bpm IS NOT NULL OR hrv_ms IS NOT NULL)
);

CREATE TRIGGER trg_health_heart_days_updated_at BEFORE UPDATE ON health_heart_days
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE INDEX health_heart_days_recent ON health_heart_days (user_id, day DESC);

-- Un consenso suo e un interruttore suo in «I tuoi consensi», come ogni lettura dal 25/10.
ALTER TABLE health_consents DROP CONSTRAINT chk_health_consent_scope;
ALTER TABLE health_consents
    ADD CONSTRAINT chk_health_consent_scope CHECK (scope IN ('steps', 'energy', 'workouts', 'sleep', 'heart'));

ALTER TABLE phone_reads_off DROP CONSTRAINT chk_phone_reads_off_what;
ALTER TABLE phone_reads_off
    ADD CONSTRAINT chk_phone_reads_off_what CHECK (what IN ('steps', 'energy', 'sleep', 'heart', 'workouts', 'location'));
