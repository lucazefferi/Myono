-- One workout can be observed by any number of providers.  Keep every normalized
-- observation so removing one provider can rebuild the canonical activity from what remains.
-- The activities table stays as the read-optimized projection used by dashboards and prompts.
ALTER TABLE activities
    ADD CONSTRAINT uq_activities_user_activity UNIQUE (user_id, id);

CREATE TABLE activity_sources (
    id                   UUID PRIMARY KEY,
    user_id              UUID NOT NULL,
    activity_id          UUID NOT NULL,
    provider             VARCHAR(24) NOT NULL,
    external_id          VARCHAR(120),
    original_app_id      VARCHAR(200),
    provider_modified_at TIMESTAMPTZ,
    start_time           TIMESTAMPTZ NOT NULL,
    sport_type           VARCHAR(30) NOT NULL,
    title                VARCHAR(120),
    duration_s           INTEGER,
    moving_time_s        INTEGER,
    distance_m           NUMERIC(10,1),
    avg_hr               SMALLINT,
    max_hr               SMALLINT,
    avg_pace_s_km        NUMERIC(6,1),
    avg_power_w          SMALLINT,
    max_power_w          SMALLINT,
    avg_cadence          SMALLINT,
    elevation_gain_m     NUMERIC(6,1),
    calories             INTEGER,
    training_load        NUMERIC(6,1),
    stored_file_path     VARCHAR(255),
    data_quality         SMALLINT NOT NULL,
    observed_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_activity_sources_owner
        FOREIGN KEY (user_id, activity_id)
        REFERENCES activities(user_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_activity_sources_provider
        CHECK (provider ~ '^[A-Z][A-Z0-9_]{1,23}$'),
    CONSTRAINT chk_activity_sources_quality
        CHECK (data_quality BETWEEN 0 AND 100)
);

CREATE UNIQUE INDEX uq_activity_sources_external
    ON activity_sources (user_id, provider, external_id)
    WHERE external_id IS NOT NULL;
CREATE INDEX idx_activity_sources_activity
    ON activity_sources (user_id, activity_id, data_quality DESC, observed_at);
CREATE INDEX idx_activity_sources_provider
    ON activity_sources (user_id, provider, activity_id);

-- Every unmerged legacy row has an unambiguous primary observation.  merged_external_id carries
-- no provider name, so inventing an origin for it would make later provider erasure dishonest;
-- those legacy secondary ids remain on activities only for compatibility during the transition.
INSERT INTO activity_sources (
    id, user_id, activity_id, provider, external_id, start_time, sport_type, title,
    duration_s, moving_time_s, distance_m, avg_hr, max_hr, avg_pace_s_km,
    avg_power_w, max_power_w, avg_cadence, elevation_gain_m, calories, training_load,
    stored_file_path, data_quality, observed_at
)
SELECT gen_random_uuid(), user_id, id, upper(source), external_id, start_time, sport_type, title,
       duration_s, moving_time_s, distance_m, avg_hr, max_hr, avg_pace_s_km,
       avg_power_w, max_power_w, avg_cadence, elevation_gain_m, calories, training_load,
       fit_file_path,
       CASE upper(source) WHEN 'MANUAL' THEN 10 WHEN 'IN_APP' THEN 20 ELSE 30 END,
       created_at
FROM activities;
