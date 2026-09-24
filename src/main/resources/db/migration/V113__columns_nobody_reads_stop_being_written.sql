-- Le colonne scritte e mai lette, primo passo: il codice smette di scriverle (scan S-164).
--
-- Deciso da Luca il 24/09: «164 cancella colonne». Si tolgono in due tempi, come ogni migrazione
-- che distrugge: durante un deploy il container di prima serve ancora, con il codice che le scrive,
-- e una colonna sparita sotto di lui e' un errore a ogni scrittura finche' non si spegne. Quindi
-- prima il codice nuovo smette di usarle, e la migrazione dopo - al deploy successivo - le toglie.
--
-- Qui l'unica cosa che serve e' che il codice nuovo possa non scrivere le due colonne NOT NULL: la
-- finestra di lettura del giorno e della notte, che serve a controllare cosa arriva e che nessuno
-- rileggeva. I due CHECK su di loro restano veri con i NULL. Le altre colonne di S-164
-- (activities.fit_file_path, activity_sources.stored_file_path, original_app_id,
-- provider_modified_at, macro_cycles.event_id, import_jobs.finished_at) sono gia' facoltative.
SET LOCAL lock_timeout = '5s';

ALTER TABLE health_daily_steps ALTER COLUMN period_start DROP NOT NULL;
ALTER TABLE health_daily_steps ALTER COLUMN period_end DROP NOT NULL;
ALTER TABLE health_sleep_nights ALTER COLUMN period_start DROP NOT NULL;
ALTER TABLE health_sleep_nights ALTER COLUMN period_end DROP NOT NULL;
