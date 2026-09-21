-- Daily aggregates only: no raw health samples, device identifiers or access tokens.
CREATE TABLE health_daily_steps (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider VARCHAR(20) NOT NULL CHECK (provider IN ('HEALTHKIT', 'HEALTH_CONNECT')),
    day DATE NOT NULL,
    time_zone VARCHAR(64) NOT NULL,
    period_start TIMESTAMPTZ NOT NULL,
    period_end TIMESTAMPTZ NOT NULL,
    steps INTEGER NOT NULL CHECK (steps BETWEEN 0 AND 200000),
    observed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, provider, day),
    CHECK (period_end > period_start),
    CHECK (period_end - period_start <= INTERVAL '26 hours')
);

-- A user's bounded history lookup needs no scan across other athletes.
CREATE INDEX health_daily_steps_recent ON health_daily_steps (user_id, day DESC);
