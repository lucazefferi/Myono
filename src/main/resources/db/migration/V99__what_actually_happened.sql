-- V99__what_actually_happened.sql
--
-- Il risultato di una gara o di un test: cio' che e' successo davvero, scritto dall'atleta.
--
-- CHIESTO COSI': "Dopo fine durata avviso in homepage che chiede di registrare risultato (tempo km
-- fc e quota per corsa, tempo ed fc per Hyrox) e creare uno storico, e box per considerazioni
-- dell'utente".
--
-- ============================================================================
-- PERCHE' UNA TABELLA NUOVA, E PERCHE' NON E' UNA COPIA DEGLI ALLENAMENTI
-- ============================================================================
--
-- La tentazione era una "tabella delle prestazioni" che raccogliesse tutto - allenamenti compresi -
-- da cui far derivare record, storici e livelli. Sarebbe stata una SECONDA COPIA di activities e
-- workout_sessions: due posti che dicono la stessa cosa, e il giorno che divergono nessuno sa
-- quale ha ragione. I record si calcolano leggendo le attivita' che gia' ci sono.
--
-- Qui dentro va solo cio' che oggi NON HA CASA: una gara corsa, un test fatto. Un'attivita'
-- importata dall'orologio e' un allenamento; una gara e' un allenamento PIU' un risultato che
-- l'atleta dichiara - il tempo ufficiale, che non coincide quasi mai con quello che segna
-- l'orologio - e una riga di calendario a cui appartiene.
--
-- ============================================================================
-- COSA C'E' DENTRO, E PERCHE' TUTTO NULLABLE TRANNE IL GIORNO
-- ============================================================================
--
-- Tempo, distanza, frequenza cardiaca media, dislivello. Quattro numeri, e per una corsa servono
-- tutti e quattro mentre per un Hyrox ne servono due: la riga e' la stessa perche' la domanda e'
-- la stessa ("com'e' andata"), e le colonne che non c'entrano restano nulle invece di diventare
-- una seconda tabella.
--
-- E nullable anche quelli che servono, perche' il momento in cui si compila questo modulo e' la
-- sera di una gara: chi non ricorda la frequenza media non deve poter essere respinto. Un
-- risultato parziale vale piu' di nessun risultato.
--
-- ============================================================================
-- UNA SOLA PER DATA SEGNATA
-- ============================================================================
--
-- UNIQUE (event_id): una gara ha un risultato, non due. E' la stessa regola di
-- AthleteEventService.markOnce - "una riga che l'applicazione scrive per conto dell'atleta deve
-- essere sicura da scrivere due volte" - vista dall'altro lato: qui a premere due volte e'
-- l'atleta, dal modulo, e senza il vincolo si ritroverebbe due tempi per la stessa gara senza
-- sapere quale conti.
--
-- In PostgreSQL due NULL non si scontrano su un UNIQUE, quindi i risultati senza una data segnata
-- dietro - un test fatto e registrato dopo, senza averlo messo in calendario prima - restano
-- quanti se ne vuole. E' voluto: li' a decidere e' l'atleta, come sul modulo delle date a mano.
--
-- ON DELETE SET NULL e non CASCADE: cancellare una gara dal calendario non puo' cancellare il
-- tempo che l'atleta ci ha fatto. La riga resta, e smette solo di essere legata a una data.
--
-- ============================================================================
--
-- RETENTION: e' la storia dell'atleta e resta finche' resta l'account. Cascata da users, quindi
-- nessun lavoro notturno da scrivere. Cresce di una riga per gara: poche decine l'anno per chi
-- gareggia molto.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

CREATE TABLE athlete_results (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    -- La data segnata a cui risponde, quando ce n'e' una.
    event_id     UUID REFERENCES athlete_events(id) ON DELETE SET NULL,

    -- Il giorno in cui e' successo. L'unica cosa obbligatoria oltre a chi.
    happened_on  DATE NOT NULL,

    -- La disciplina, copiata dalla data segnata quando viene da li'. Serve a leggere i numeri: un
    -- tempo di 1h20 su una corsa e su un Hyrox non vogliono dire la stessa cosa.
    sport        VARCHAR(20),

    duration_s   INTEGER,
    distance_m   NUMERIC(10, 1),
    avg_hr       SMALLINT,
    elevation_m  NUMERIC(6, 1),

    -- "Tue considerazioni": lo stesso campo, con lo stesso nome, di ogni altro posto in cui
    -- l'atleta ha qualcosa da aggiungere. Piu' lungo delle altre note perche' la sera di una gara
    -- si ha di piu' da dire.
    note         VARCHAR(1000),

    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_athlete_results_event UNIQUE (event_id),
    -- Gli stessi estremi delle colonne omologhe su activities, cosi' un numero che li' e'
    -- accettabile non viene respinto qui.
    CONSTRAINT chk_athlete_results_duration
        CHECK (duration_s IS NULL OR duration_s BETWEEN 1 AND 604800),
    CONSTRAINT chk_athlete_results_distance
        CHECK (distance_m IS NULL OR distance_m BETWEEN 0 AND 1000000),
    CONSTRAINT chk_athlete_results_hr
        CHECK (avg_hr IS NULL OR avg_hr BETWEEN 30 AND 250),
    CONSTRAINT chk_athlete_results_elevation
        CHECK (elevation_m IS NULL OR elevation_m BETWEEN 0 AND 30000)
);

-- Letta in un modo solo: "i risultati di questo atleta, dal piu' recente". Lo storico e la pagina
-- delle gare partono da qui.
CREATE INDEX idx_athlete_results_user_day ON athlete_results (user_id, happened_on DESC);

-- E l'indice sulla chiave esterna, che PostgreSQL non mette da solo: senza, cancellare una data
-- segnata scandisce questa tabella intera. Parziale, perche' i risultati senza una data dietro al
-- controllo di integrita' non servono mai.
CREATE INDEX idx_athlete_results_event ON athlete_results (event_id)
    WHERE event_id IS NOT NULL;

COMMENT ON TABLE athlete_results IS
    'Com''e'' andata una gara o un test: il tempo che l''atleta dichiara, non quello che ha '
    'registrato l''orologio. Non e'' una copia degli allenamenti - i record si calcolano da '
    'activities - tiene solo cio'' che oggi non ha casa.';
