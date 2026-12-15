SET LOCAL lock_timeout = '5s';

-- V292__heart_bands_and_sleep_stages.sql
--
-- Il battito minimo e massimo ogni due ore, e le fasi di ogni notte, letti dal telefono (15/12, Luca: «Il grafico battito
-- [...] 12 colonne, una ogni due ore», «Sonno a gradini»). Due colonne di testo sulle tabelle che ci sono, non tabelle
-- nuove: chi cancella da health_heart_days e da health_sleep_nights (l'account, «Elimina i dati importati», il reset, la
-- notte dopo dodici mesi) cancella anche queste, senza un percorso in più.
--
-- bands: dodici fasce dalla mezzanotte del giorno, separate da una virgola, «min-max» o vuote dove il telefono non ha
-- letto niente («47-62,,55-108,...»). stages: i tratti della notte, separati da una virgola, una lettera per fase (A
-- sveglio, R REM, C principale, D profondo) e i minuti dalle 18:00 della sera prima, inizio e fine («C35-60,D60-95»).
-- La forma la controlla il server prima di scrivere (HealthHeartService, HealthSleepService); qui il tetto della misura.
ALTER TABLE health_heart_days ADD COLUMN bands VARCHAR(120);
ALTER TABLE health_heart_days ADD CONSTRAINT chk_health_heart_days_bands
    CHECK (bands IS NULL OR bands ~ '^(([0-9]{2,3}-[0-9]{2,3})?,){11}([0-9]{2,3}-[0-9]{2,3})?$');

-- Un giorno con le sole fasce, senza riposo né HRV, è un giorno che c'è.
ALTER TABLE health_heart_days DROP CONSTRAINT health_heart_days_check;
ALTER TABLE health_heart_days ADD CONSTRAINT chk_health_heart_days_said
    CHECK (resting_bpm IS NOT NULL OR hrv_ms IS NOT NULL OR bands IS NOT NULL);

ALTER TABLE health_sleep_nights ADD COLUMN stages VARCHAR(4000);
ALTER TABLE health_sleep_nights ADD CONSTRAINT chk_health_sleep_nights_stages
    CHECK (stages IS NULL OR stages ~ '^[ARCD][0-9]{1,4}-[0-9]{1,4}(,[ARCD][0-9]{1,4}-[0-9]{1,4})*$');
