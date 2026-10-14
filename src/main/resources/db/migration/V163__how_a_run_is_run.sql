SET LOCAL lock_timeout = '5s';

-- V163__how_a_run_is_run.sql
--
-- Luca, 14/10: «deve ricreare qualsiasi grafico gli venga caricato o sincronizzato come coi file fit. E deve anche
-- registrare oscillazione e rapporto verticale e tempo di contatto». docs/DECISIONI.md 2026-10-14 (5).
--
-- activities: la media di tre misure della corsa, dal .FIT (la sessione) o dallo screenshot dell'orologio.
--   avg_vertical_oscillation_mm  quanto sale e scende il corpo a ogni passo, in millimetri (8,4 cm = 84,0)
--   avg_vertical_ratio           l'oscillazione divisa per la lunghezza del passo, in percento (7,8)
--   avg_ground_contact_ms        quanto resta il piede a terra a ogni passo, in millisecondi (245)
--
-- telemetry_samples: le stesse tre, lettura per lettura, per i loro grafici. Nullabili e senza default: e' la sola
-- aggiunta che TimescaleDB fa su una hypertable compressa, e su nessuna riga di prima c'e' un valore da scrivere.
--
-- activities.series_from_photo: le serie di questo allenamento le ha ricostruite il server dai grafici di uno
-- screenshot - forme e valori approssimati. Un .FIT o Strava che arriva dopo le sostituisce (TelemetryIntake), dove
-- invece una serie di un dispositivo non si sostituisce mai.
--
-- CHI CANCELLA, E QUANDO: le colonne vivono con la loro riga - l'allenamento cancellato, l'account, il reset; le
-- letture dopo tredici mesi con la politica di V5, come tutte le altre.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: colonne vuote.

ALTER TABLE activities
    ADD COLUMN avg_vertical_oscillation_mm NUMERIC(5, 1),
    ADD COLUMN avg_vertical_ratio NUMERIC(4, 2),
    ADD COLUMN avg_ground_contact_ms SMALLINT,
    ADD COLUMN series_from_photo BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE telemetry_samples ADD COLUMN vertical_oscillation_mm REAL;
ALTER TABLE telemetry_samples ADD COLUMN vertical_ratio REAL;
ALTER TABLE telemetry_samples ADD COLUMN ground_contact_ms SMALLINT;
