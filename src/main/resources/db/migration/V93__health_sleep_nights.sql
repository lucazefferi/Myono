-- Il sonno di una notte, un numero per notte. Nessun campione, nessuna fase, nessun dispositivo.

-- Tabella a parte e non una colonna su health_daily_steps: una notte non e' un giorno. La notte che
-- conta e' quella che finisce al risveglio, quindi comincia la sera prima - sommarla dentro alla
-- riga del giorno solare vorrebbe dire spezzare ogni notte normale a mezzanotte e mostrare tre ore
-- ieri e quattro oggi. Il giorno qui e' quello in cui ci si e' svegliati.
CREATE TABLE health_sleep_nights (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider VARCHAR(20) NOT NULL CHECK (provider IN ('HEALTHKIT', 'HEALTH_CONNECT')),
    day DATE NOT NULL,
    time_zone VARCHAR(64) NOT NULL,
    period_start TIMESTAMPTZ NOT NULL,
    period_end TIMESTAMPTZ NOT NULL,
    minutes_asleep INTEGER NOT NULL CHECK (minutes_asleep BETWEEN 0 AND 1200),
    observed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, provider, day),
    CHECK (period_end > period_start),
    CHECK (period_end - period_start <= INTERVAL '20 hours')
);

-- Stesso indice della tabella dei passi, per la stessa ragione: la cronologia di un atleta si legge
-- senza attraversare quella degli altri.
CREATE INDEX health_sleep_nights_recent ON health_sleep_nights (user_id, day DESC);
