SET LOCAL lock_timeout = '5s';

-- V201__a_rest_day_remembers_its_hours.sql
--
-- Un giorno messo a riposo dal foglio «Riorganizza» ricorda le ore che aveva (Luca, 04/11: «quando deseleziono mantiene
-- memorizzata la scelta precedente sulle ore disponibili, semplicemente non la applica. Quando tocco di nuovo la seleziona e
-- riapplica»). Solo su un giorno di riposo: su un giorno con le ore le ore sono quelle di minutes. Una colonna nuova e vuota,
-- quindi nessuna riga da riscrivere.
ALTER TABLE athlete_week_days
    ADD COLUMN kept_minutes smallint
        CONSTRAINT ck_athlete_week_days_kept CHECK (kept_minutes IS NULL
            OR (minutes IS NULL AND kept_minutes BETWEEN 60 AND 600 AND kept_minutes % 30 = 0));
