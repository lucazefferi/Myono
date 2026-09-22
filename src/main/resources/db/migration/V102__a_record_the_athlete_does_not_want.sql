-- I record calcolati che l'atleta ha tolto.
--
-- PERCHE' UNA TABELLA E NON UNA COLONNA. Un record di corsa o di palestra non e' una riga: e' il
-- risultato di una query sulle attivita' e sulle serie spuntate. Non c'e' niente da cancellare -
-- cancellare la seduta vorrebbe dire buttare l'allenamento per togliere un numero sbagliato. Quello
-- che si puo' registrare e' la decisione dell'atleta: "questo non contarlo".
--
-- CHIESTO COSI': "inserisci bottone elimina record da tutti i record". Su quelli scritti a mano
-- elimina la riga; su quelli calcolati non c'e' riga, quindi si scrive qui che non vanno mostrati.
--
-- LA CHIAVE E' AREA + NOME, non un id: l'id di un record calcolato non esiste: cambia a ogni
-- lettura. Il nome e' confrontato senza maiuscole e senza spazi ai bordi, la stessa chiave con cui
-- la query raggruppa i massimali - quindi combaciano per costruzione.
--
-- RETENTION: e' una decisione dell'atleta e resta finche' resta l'account, come le sue note e i suoi
-- record scritti a mano. Nessun lavoro notturno la tocca; cresce di una riga ogni volta che qualcuno
-- toglie un numero, cioe' quasi mai.
CREATE TABLE athlete_hidden_records (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    area        VARCHAR(16) NOT NULL,
    label       VARCHAR(120) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT athlete_hidden_records_area_known
        CHECK (area IN ('RUN', 'GYM', 'HYROX', 'SWIM', 'OTHER'))
);

-- Una volta sola per cosa: toglierlo due volte e' lo stesso gesto, non due righe.
CREATE UNIQUE INDEX idx_athlete_hidden_records_one
    ON athlete_hidden_records (user_id, area, lower(btrim(label)));

COMMENT ON TABLE athlete_hidden_records IS
    'I record calcolati che l''atleta ha tolto: non c''e'' una riga da cancellare, quindi si registra la decisione.';
