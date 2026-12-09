SET LOCAL lock_timeout = '5s';

-- Quali letture del telefono l'atleta ha visto quando ha scelto i suoi consensi (09/12, Luca: «forza obbligatoriamente la
-- scelta dei consensi per chi ha già fatto il primo accesso»). Un numero per insieme di letture: 1 fino al 09/12 (passi,
-- calorie, sonno, allenamenti), 2 con il battito a riposo e la HRV (V278). Chi ha chiuso l'ingresso con un numero più
-- basso di quello dell'applicazione (UserAccount.PHONE_READS_NOW) trova sulla Home il foglio della novità, che non si
-- chiude finché non ha guardato «I tuoi consensi» e toccato «Fatto»; chi entra per la prima volta lo sceglie nell'ingresso,
-- con il numero di adesso, e il foglio non lo vede.
--
-- Chi ha scelto nell'ingresso dal rilascio del battito (v1.25.83, 09/12 16:37 UTC) aveva già la riga del battito davanti:
-- parte da 2. Tutti gli altri da 0.
--
-- Chi cancella: una colonna della riga dell'atleta, che se ne va con l'account. Nessun dato personale.
ALTER TABLE users ADD COLUMN phone_reads_seen SMALLINT NOT NULL DEFAULT 0
    CONSTRAINT users_phone_reads_seen_check CHECK (phone_reads_seen >= 0);

UPDATE users SET phone_reads_seen = 2 WHERE phone_reads_chosen_at >= TIMESTAMPTZ '2026-12-09 16:36:00+00';
