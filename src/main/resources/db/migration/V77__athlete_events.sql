-- V77__athlete_events.sql
--
-- Le date che contano: una gara, un test, il rientro dopo uno stop, un intervento.
--
-- CHIESTO COSI': "aggiungi un box sotto 'aggiungi allenamento manualmente' chiamato 'aggiungi una
-- gara o un evento' che apre il calendario e permette di memorizzare la data precisa per un evento
-- importante (gara, test, rientro in attivita', un intervento chirurgico ecc)".
--
-- IL DIFETTO CHE CHIUDE. Queste date vivevano solo come frasi nelle note: "oggi ho una gara da 5 km
-- e voglio stare sui 5:10 di passo". Una frase cosi' e' giusta il giorno in cui si scrive e sbagliata
-- il giorno dopo, e il coach l'ha letta come ancora vera - "con la gara di 5 km in arrivo" il giorno
-- DOPO la gara. Una data e' un dato: con una data si sa se l'evento e' ieri o fra tre settimane, e i
-- giorni che mancano si contano in Java come tutto il resto.
--
-- IL TIPO, e non una casella di testo: cambia cosa se ne fa il coach. I giorni prima di una gara si
-- scaricano, quelli prima di un intervento no; un rientro guarda avanti con prudenza, una gara con
-- freschezza.
--
-- NIENTE DATI PERSONALI QUI DENTRO: e' una tabella vuota, e le righe le scrivono gli atleti.

CREATE TABLE athlete_events (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    -- Il giorno, e solo il giorno. Nessuna ora: "la gara e' il 12 ottobre" e' come la gente scrive
    -- una data importante, e un'ora predefinita sarebbe un orario che nessuno ha scelto - lo stesso
    -- motivo per cui planned_sessions.planned_at puo' essere nullo.
    event_on   DATE NOT NULL,

    kind       VARCHAR(20) NOT NULL,

    -- Come la chiama l'atleta: "Mezza di Verona", "Test 5000", "Visita di controllo".
    title      VARCHAR(120) NOT NULL,

    -- Quello che vuole aggiungerci, se vuole. Facoltativo come ogni altra nota.
    note       VARCHAR(300),

    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_athlete_events_kind
        CHECK (kind IN ('RACE', 'TEST', 'RETURN', 'SURGERY', 'OTHER'))
);

-- Letto sempre nello stesso modo: gli eventi di un atleta in ordine di data.
CREATE INDEX idx_athlete_events_user_day ON athlete_events (user_id, event_on);

COMMENT ON TABLE athlete_events IS
    'Le date che l''atleta ha segnato - gara, test, rientro, intervento. Esistono perche'' una data '
    'scritta in una nota e'' giusta un giorno solo, e il coach la leggeva come ancora vera.';
