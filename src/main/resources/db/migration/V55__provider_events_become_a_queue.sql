-- V55__provider_events_become_a_queue.sql
-- La tabella degli eventi ricevuti da Strava diventa la coda che li lavora.
--
-- COM'ERA, E PERCHE' NON BASTAVA. La riga serviva solo a riconoscere un doppione: arriva l'evento,
-- si scrive la chiave, e il lavoro vero veniva accodato a un executor in memoria (2 thread, coda 8).
-- Due conseguenze, tutte e due invisibili finche' non succedono davvero.
--
-- 1. Un riavvio - e su Railway un rilascio e' un riavvio - perde tutto cio' che era in volo.
-- 2. Con piu' di dieci eventi insieme l'executor rifiuta, l'evento viene scartato con un warning...
--    e la chiave di deduplica era GIA' scritta. Strava riprova con lo stesso corpo, la chiave
--    coincide, il ritentativo viene riconosciuto come doppione e buttato via. L'allenamento non
--    arriva piu', e nessuno se ne accorge: non c'e' un errore, c'e' un silenzio.
--
-- COSA CAMBIA. La riga smette di essere una ricevuta e diventa un lavoro: ha uno stato, quante volte
-- ci si e' provato, e quando riprovare. Chi riceve il webhook scrive la riga e risponde 200; un
-- poller la prende, la lavora, e la segna fatta o la rimanda piu' in la'. Se il processo muore a
-- meta', la riga resta PENDING e viene ripresa - che e' esattamente cio' che una coda in memoria non
-- puo' fare.
--
-- NIENTE BROKER. E' lo stesso meccanismo che gli import .FIT usano da sempre in questo progetto:
-- una tabella, "FOR UPDATE SKIP LOCKED", un poller. RabbitMQ farebbe la stessa cosa con un servizio
-- in piu' da tenere in piedi, e ha senso il giorno in cui i consumatori diventano due.

ALTER TABLE provider_events
    ADD COLUMN status          VARCHAR(12) NOT NULL DEFAULT 'DONE',
    ADD COLUMN attempts        SMALLINT    NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN last_error      VARCHAR(300);

-- DEFAULT 'DONE' per le righe che esistono gia': sono eventi ricevuti prima di questa migrazione,
-- il cui lavoro e' stato fatto (o perso) tempo fa. Riprovarli tutti al primo avvio significherebbe
-- una raffica di chiamate a Strava per attivita' che ci sono gia'. Le righe nuove arrivano PENDING
-- perche' e' l'applicazione a scriverne lo stato, non il default.
ALTER TABLE provider_events
    ADD CONSTRAINT chk_provider_events_status
        CHECK (status IN ('PENDING', 'DONE', 'FAILED'));

-- L'indice che serve al poller, e solo a lui: le righe da lavorare sono una piccolissima parte del
-- totale, quindi e' parziale. Un indice su tutta la tabella indicizzerebbe soprattutto righe DONE,
-- che nessuno cerca piu'.
CREATE INDEX idx_provider_events_pending
    ON provider_events (next_attempt_at)
    WHERE status = 'PENDING';

COMMENT ON COLUMN provider_events.status IS
    'PENDING = da lavorare, DONE = importato, FAILED = tentativi esauriti.';
COMMENT ON COLUMN provider_events.next_attempt_at IS
    'Non prima di questo istante: e'' l''attesa progressiva fra un tentativo e il successivo.';
