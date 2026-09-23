-- V106__the_week_can_be_rearranged.sql
--
-- Quello che serve a riorganizzare una settimana intera, invece di spostare una seduta alla volta.
--
-- CHIESTO COSI': "dovrebbe sapere che io corro e faccio palestra in giorni diversi e riadattare tutta
-- la settimana, non semplicemente spostare corsa allo stesso giorno di palestra". Il coach aveva uno
-- strumento solo, che sposta una seduta: gli e' stato chiesto "sposta la corsa a domani" e ha messo
-- le ripetute sopra la palestra.
--
-- 1. CHE TIPO DI SEDUTA E'. Una riga dell'agenda sapeva "corsa, 8 km" e una nota libera: abbastanza
--    per disegnarla, non per sapere se e' un lento che si puo' accorciare o le ripetute che non si
--    mettono il giorno dopo un lungo. Gli stessi nomi di SessionKind, che il generatore del programma
--    usa gia'. NULL per le sedute scritte a mano e per quelle gia' in agenda: il tipo lo ricava Java
--    in lettura (WeekRearranger.kindOf), e non una UPDATE qui, perche' la regola per ricavarlo - le
--    ripetute nella nota, la corsa piu' lunga della settimana - deve essere una sola, e quella che
--    serve alle righe nuove scritte a mano e' la stessa.
--
-- 2. COME L'ATLETA ORGANIZZA LA SETTIMANA. Due valori, NULL vuol dire "non l'ha detto":
--    - separate_run_and_gym: corsa e palestra in giorni diversi. Se non l'ha detto, lo si ricava dallo
--      storico (WeekHabits), ed e' dichiarato come ricavato e non come scelto.
--    - never_train_days: i giorni in cui non si allena mai, come maschera di bit (lunedi' = 1,
--      domenica = 64). Una colonna sola e non sette, perche' si legge e si scrive sempre intera.
--
-- 3. PER TORNARE INDIETRO. Una riorganizzazione cambia quattro o cinque sedute in un colpo, e
--    rimetterle a mano una per una e' esattamente il lavoro che l'atleta non vuole fare. Sulla
--    conversazione in cui e' stata confermata resta l'inverso - JSON scritto dal server, mai dal
--    modello - finche' la prossima non lo sostituisce.
--
-- RETENTION: tutto e' profilo, agenda o conversazione, e se ne va con loro (cascade da users).
-- L'inverso e' uno solo per conversazione e si sovrascrive: non cresce. Nessun lavoro nuovo.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: colonne vuote, riempite dagli atleti.

ALTER TABLE planned_sessions ADD COLUMN session_kind VARCHAR(16);

ALTER TABLE planned_sessions ADD CONSTRAINT chk_planned_session_kind
    CHECK (session_kind IS NULL OR session_kind IN (
        'EASY_RUN', 'LONG_RUN', 'QUALITY', 'COMPROMISED', 'STRENGTH', 'METCON', 'RACE', 'REST'));

COMMENT ON COLUMN planned_sessions.session_kind IS
    'Che seduta e'' (SessionKind). NULL: scritta a mano o prima di V106, il tipo lo ricava Java.';

ALTER TABLE users ADD COLUMN separate_run_and_gym BOOLEAN;

ALTER TABLE users ADD COLUMN never_train_days SMALLINT;

ALTER TABLE users ADD CONSTRAINT chk_users_never_train_days
    CHECK (never_train_days IS NULL OR never_train_days BETWEEN 0 AND 127);

COMMENT ON COLUMN users.separate_run_and_gym IS
    'Corsa e palestra in giorni diversi. NULL: non l''ha detto, lo si ricava dallo storico.';

COMMENT ON COLUMN users.never_train_days IS
    'Giorni in cui non si allena mai, bit per giorno (lunedi'' = 1 ... domenica = 64). NULL: nessuno.';

ALTER TABLE chat_conversations ADD COLUMN rearrangement_undo TEXT;

ALTER TABLE chat_conversations ADD COLUMN rearrangement_undo_at TIMESTAMPTZ;

COMMENT ON COLUMN chat_conversations.rearrangement_undo IS
    'L''inverso dell''ultima settimana riorganizzata in questa conversazione, scritto dal server.';
