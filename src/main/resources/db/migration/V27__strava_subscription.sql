-- Where Strava is delivering, remembered across restarts.
--
-- The id of the push subscription lived in an AtomicLong. That is fine while the process is up and
-- useless the moment it is not: every deploy started at zero and had to ask Strava again, and the
-- callback refuses every event until it has an answer. If Strava happened to be unreachable during
-- that one request the id stayed zero for the whole life of the process, and workouts were dropped
-- silently until the next restart.
--
-- The environment variable was the workaround, and it is a poor one: it has to be filled in by hand
-- after the first registration, and it goes stale without a sound the day the public address
-- changes, because a new address means a new subscription and a new id. A value the application
-- discovers should be stored by the application.
--
-- One row, enforced by the primary key rather than by hoping. `only_row` can only be true, so a
-- second insert collides instead of quietly creating a second opinion about where Strava is
-- delivering.
--
-- Not in provider_connections: that table is one row per athlete's own Strava account, and this is
-- one subscription for the whole deployment. Putting a deployment-wide fact in a per-user table
-- would mean choosing an arbitrary user to own it.
CREATE TABLE strava_subscription (
    only_row     boolean                  NOT NULL DEFAULT true,
    id           bigint                   NOT NULL,
    callback_url varchar(300)             NOT NULL,
    updated_at   timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT pk_strava_subscription PRIMARY KEY (only_row),
    CONSTRAINT chk_strava_subscription_single CHECK (only_row),
    CONSTRAINT chk_strava_subscription_id CHECK (id > 0)
);

COMMENT ON TABLE strava_subscription IS
    'The single push subscription this deployment has registered with Strava.';
COMMENT ON COLUMN strava_subscription.callback_url IS
    'The address it was registered for. Stored for diagnosis: when it stops matching the running '
    'deployment, the subscription is about to be replaced.';
