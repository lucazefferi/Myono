SET LOCAL lock_timeout = '5s';

-- La marca di un allenamento arrivato dal telefono (05/12, Luca: «Etichetta myono+salute o myono+garmin, myono+suunto ecc»;
-- docs/DECISIONI.md 2026-12-05 (3)). activity_sources.device_brand: la chiave che il telefono riconosce dal nome dell'app
-- che ha registrato l'allenamento - Garmin Connect, l'app di Suunto, l'Apple Watch - e manda al posto del nome stesso, che
-- dal 24/09 (scan S-164) non lascia il telefono. Solo le chiavi dell'elenco chiuso (DeviceBrand), o null: un'app che il
-- telefono non riconosce, un'osservazione che non viene dal telefono, e tutte le righe di prima.
--
-- Niente di personale qui: la colonna nasce vuota, e la riempiono gli invii del telefono.
--
-- Chi cancella da qui: nessuno a parte. È una colonna di un'osservazione, che è già la storia dell'atleta: se ne va con
-- la riga, con l'allenamento e con l'account (ON DELETE CASCADE di V88), e con il consenso del telefono ritirato
-- (PhoneImports, che toglie le osservazioni HEALTHKIT e HEALTH_CONNECT). Nessun indice: si legge per allenamento, con
-- l'indice che c'è già (idx_activity_sources_activity), e nessuna chiave esterna.
ALTER TABLE activity_sources
    ADD COLUMN device_brand VARCHAR(16),
    ADD CONSTRAINT chk_activity_sources_device_brand
        CHECK (device_brand IN ('garmin', 'suunto', 'polar', 'coros', 'wahoo', 'apple_watch', 'strava', 'zwift'));
