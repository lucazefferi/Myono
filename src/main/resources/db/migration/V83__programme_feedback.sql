-- V83__programme_feedback.sql
--
-- Il feedback dell'atleta sul programma, e le due correzioni che ne escono.
--
-- CHIESTO COSI': "deve generare un programma di 12 settimane, visionabili una ad una e chiedere
-- feedback all'utente per poter fare modifiche".
--
-- IL FEEDBACK NON E' UN COMMENTO, E' UN INGRESSO DEL CALCOLO. E' la ragione per cui qui ci sono due
-- colonne su macro_cycles e non solo una tabella di note: "troppo volume" deve abbassare i
-- chilometri di tutte e dodici le settimane subito, senza spendere un'interazione con il modello e
-- senza cambiare niente altro - stessi giorni, stessi passi, stessa forma della periodizzazione. Un
-- feedback che finisce solo in una nota e' un feedback che l'atleta scrive una volta sola, perche'
-- la seconda volta ha gia' visto che non cambia niente.
--
-- E' anche il motivo per cui e' un FATTORE e non dei chilometri: il taglio deve valere per tutte le
-- settimane nella stessa proporzione. Sottrarre dieci chilometri alla settimana di scarico e a
-- quella di picco e' la stessa cifra e non e' la stessa cosa.
--
-- LA NOTA LIBERA RESTA, in una tabella sua. Non entra nel calcolo - nessuno sa cosa farne
-- meccanicamente - ma e' quello che il coach deve leggere quando commenta la settimana, ed e'
-- l'unico posto in cui finisce il "perche'" di una correzione. Legata alla settimana e non solo al
-- blocco: "questa settimana e' troppo" e "questo programma e' troppo" sono due frasi diverse.
--
-- ADDITIVA. Due colonne con un valore di ripiego che riproduce esattamente il comportamento di
-- prima (fattore 1,00 e nessun giorno occupato) e una tabella nuova: un blocco gia' aperto continua
-- a generare lo stesso programma di ieri.
--
-- NIENTE DATI PERSONALI QUI DENTRO: le righe le scrivono gli atleti.

ALTER TABLE macro_cycles
    ADD COLUMN volume_factor NUMERIC(3,2) NOT NULL DEFAULT 1.00,
    -- I giorni in cui l'atleta ha detto che non puo', separati da virgola e con il nome che usa
    -- java.time.DayOfWeek: 'SATURDAY,SUNDAY'. Una stringa e non sette booleani perche' e' un insieme
    -- letto sempre intero e mai interrogato per elemento - nessuna query chiede "chi non puo' il
    -- martedi'" - e sette colonne sarebbero sette posti in cui dimenticarne una.
    ADD COLUMN unavailable_days VARCHAR(70);

ALTER TABLE macro_cycles
    ADD CONSTRAINT chk_macro_cycles_volume_factor
        -- Meta' e mezzo, non di piu'. Un fattore fuori da questa forbice non e' una correzione del
        -- programma, e' un altro programma, e va rifatto il modulo con gli altri numeri.
        CHECK (volume_factor BETWEEN 0.50 AND 1.50);

CREATE TABLE macro_cycle_feedback (
    id           UUID PRIMARY KEY,
    cycle_id     UUID NOT NULL REFERENCES macro_cycles(id) ON DELETE CASCADE,

    -- Su quale settimana. Quella che l'atleta stava guardando quando ha scritto.
    week_number  SMALLINT NOT NULL,

    -- Cosa ha premuto: la correzione strutturata, quella che ha davvero cambiato i numeri.
    adjustment   VARCHAR(20) NOT NULL,

    -- E cosa ha scritto, se ha scritto. Facoltativo come ogni altra nota.
    note         VARCHAR(600),

    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_macro_cycle_feedback_adjustment
        CHECK (adjustment IN ('LESS_VOLUME', 'MORE_VOLUME', 'FEWER_DAYS', 'MORE_DAYS', 'NOTE_ONLY'))
);

CREATE INDEX idx_macro_cycle_feedback_cycle ON macro_cycle_feedback (cycle_id, week_number);

COMMENT ON TABLE macro_cycle_feedback IS
    'Cosa l''atleta ha detto di una settimana del programma. Le correzioni strutturate hanno gia'' '
    'cambiato i numeri sul ciclo; qui resta il perche'', che e'' l''unica parte che il coach legge.';
