-- Le colonne scritte e mai lette, secondo passo: si tolgono (scan S-164).
--
-- Deciso da Luca il 24/09: «164 cancella colonne», e «vai con V114» dopo che il primo passo (V113 e
-- il codice che non le usa piu') era in produzione con il deploy SUCCESS. Il container che serve
-- durante questo deploy e' gia' quello che non le nomina, quindi toglierle non rompe niente: provato
-- sul banco, con queste colonne tolte il codice passa tutte le IT, e quello di prima non parte.
--
-- Cosa si perde, ed e' quello che si e' deciso di perdere: il percorso di un .FIT che non esiste
-- piu', l'app e l'ora di modifica di un allenamento del telefono, il collegamento del blocco alla
-- gara (la gara resta in calendario), l'ora di fine di un'importazione, le finestre di lettura di
-- passi e sonno. Con le colonne vanno i vincoli che le nominano: la chiave esterna e l'indice di
-- event_id, i due CHECK sulle finestre.
--
-- Restano, per decisione di Luca, le quattro colonne della telemetria (velocita', potenza, cadenza,
-- distanza per campione): «a tendere magari riusciamo ad importare quelle statistiche».
--
-- Un DROP COLUMN in PostgreSQL cambia il catalogo e non riscrive la tabella: istantaneo, ma prende
-- ogni tabella in esclusiva per quell'istante, e il lock_timeout ferma il deploy invece di mettere
-- in coda tutti.
SET LOCAL lock_timeout = '5s';

ALTER TABLE activities DROP COLUMN IF EXISTS fit_file_path;
ALTER TABLE activity_sources DROP COLUMN IF EXISTS stored_file_path;
ALTER TABLE activity_sources DROP COLUMN IF EXISTS original_app_id;
ALTER TABLE activity_sources DROP COLUMN IF EXISTS provider_modified_at;
ALTER TABLE macro_cycles DROP COLUMN IF EXISTS event_id;
ALTER TABLE import_jobs DROP COLUMN IF EXISTS finished_at;
ALTER TABLE health_daily_steps DROP COLUMN IF EXISTS period_start;
ALTER TABLE health_daily_steps DROP COLUMN IF EXISTS period_end;
ALTER TABLE health_sleep_nights DROP COLUMN IF EXISTS period_start;
ALTER TABLE health_sleep_nights DROP COLUMN IF EXISTS period_end;
