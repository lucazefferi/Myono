SET LOCAL lock_timeout = '5s';

-- Da dove l'ultimo accesso, per la pagina «Utenti» degli admin (docs/DECISIONI.md 2026-11-26 (5)). Luca, 26/11: «nel
-- pannello admin utenti a fianco a ognuno venga scritto da dove si collegano, se da iPhone, da Android o da web app, o
-- meglio da dove è stato fatto l'ultimo accesso».
--
-- users.last_seen_on: il tipo di dispositivo dell'ultimo accesso (users.last_seen_at, V247), scritto insieme a lui - l'app
-- per iPhone, l'app per Android o il sito, letto dal segno «MyonoApp/N» dello User-Agent. Una parola sola, riscritta ogni
-- volta: nessun modello di telefono, nessuna versione, nessun indirizzo, nessuna storia.
-- CHI CANCELLA, E QUANDO: è una colonna della riga dell'account, e se ne va con lui, come last_seen_at. L'export
-- dell'atleta la porta con la riga (scripts/export-athlete.sql, users.*).
--
-- Nessun riempimento: il dispositivo degli accessi di prima non l'ha mai scritto nessuno, e la pagina tace finché il
-- prossimo accesso non lo dice. Una colonna nuova e vuota: nessuna riscrittura della tabella.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna e il suo vincolo.

ALTER TABLE users ADD COLUMN last_seen_on TEXT
    CONSTRAINT users_last_seen_on_check CHECK (last_seen_on IN ('IPHONE', 'ANDROID', 'WEB'));
