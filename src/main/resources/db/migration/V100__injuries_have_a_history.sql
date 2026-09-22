-- V100__injuries_have_a_history.sql
--
-- Lo storico degli infortuni: cosa, quando, e se si e' risolto.
--
-- CHIESTO COSI': "Storico infortuni: inserimento a mano di nome infortunio, data, e spuntare
-- risolto con check e spunta con data di risoluzione".
--
-- PERCHE' UNA TABELLA E NON UN TIPO DI athlete_events. Una data segnata e' un PUNTO - la gara e' il
-- 12 ottobre - e un infortunio e' un INTERVALLO: comincia, dura, e a un certo punto finisce. Due
-- colonne di data sulla tabella delle date segnate vorrebbero dire una data di fine nulla su ogni
-- gara del calendario, cioe' una colonna che per il 95% delle righe non vuol dire niente.
--
-- E le due cose si leggono in momenti diversi: le date segnate le guarda il calendario, gli
-- infortuni li guarda chi decide cosa far fare oggi. "Sono fermo da tre settimane per il
-- soleo" e' un fatto sul presente; "il 12 ottobre c'e' una gara" e' un fatto sul futuro.
--
-- RISOLTO E' UNA DATA, NON UN FLAG. Una spunta direbbe "adesso sta bene" e perderebbe quando e'
-- guarito - che e' esattamente il numero che serve per sapere quanto e' durato, e quanto tempo e'
-- passato da allora. Il flag si ricava dalla data (risolto = resolved_on IS NOT NULL) e non si
-- tiene due volte: due verita' sulla stessa cosa divergono sempre.
--
-- RETENTION: e' la storia dell'atleta e resta finche' resta l'account. Cascata da users. Cresce di
-- pochissimo - un infortunio l'anno per chi e' sfortunato - e non serve nessun lavoro notturno.
--
-- NIENTE DATI PERSONALI QUI DENTRO. Il nome dell'infortunio lo scrive l'atleta ed e' un dato di
-- salute che vive solo nella sua riga, cancellata con il suo account.

CREATE TABLE athlete_injuries (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    -- Come lo chiama l'atleta: "soleo destro", "spalla", "frattura metatarso".
    name        VARCHAR(120) NOT NULL,

    started_on  DATE NOT NULL,

    -- Nulla finche' non e' guarito. Il giorno in cui lo e', e non una spunta: la spunta perde
    -- quanto e' durato, che e' il numero che serve.
    resolved_on DATE,

    note        VARCHAR(1000),

    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- Non si guarisce prima di essersi fatti male.
    CONSTRAINT chk_athlete_injuries_order
        CHECK (resolved_on IS NULL OR resolved_on >= started_on)
);

-- Letta in un modo solo: "gli infortuni di questo atleta, dal piu' recente".
CREATE INDEX idx_athlete_injuries_user_day ON athlete_injuries (user_id, started_on DESC);

COMMENT ON TABLE athlete_injuries IS
    'Gli infortuni dell''atleta: cosa, da quando, e da quando e'' passato. Un intervallo e non una '
    'data, che e'' la ragione per cui non sta in athlete_events.';
