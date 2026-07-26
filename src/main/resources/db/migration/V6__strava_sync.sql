CREATE TABLE provider_connections (
    id                       UUID PRIMARY KEY,
    user_id                  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider                 VARCHAR(20) NOT NULL,
    provider_user_id         BIGINT NOT NULL,
    access_token_ciphertext  TEXT NOT NULL,
    refresh_token_ciphertext TEXT NOT NULL,
    token_expires_at         TIMESTAMPTZ NOT NULL,
    last_synced_at           TIMESTAMPTZ,
    manual_sync_day          DATE,
    manual_sync_count        SMALLINT NOT NULL DEFAULT 0,
    last_manual_sync_at      TIMESTAMPTZ,
    status                   VARCHAR(20) NOT NULL DEFAULT 'CONNECTED',
    last_error               VARCHAR(500),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_provider_connection_user UNIQUE (user_id, provider),
    CONSTRAINT uq_provider_connection_owner UNIQUE (provider, provider_user_id),
    CONSTRAINT chk_provider_connection_status
        CHECK (status IN ('CONNECTED', 'SYNCING', 'ERROR')),
    CONSTRAINT chk_provider_connection_manual_count
        CHECK (manual_sync_count BETWEEN 0 AND 4)
);

CREATE INDEX idx_provider_connections_owner
    ON provider_connections (provider, provider_user_id);

CREATE TABLE provider_events (
    dedup_key          VARCHAR(64) PRIMARY KEY,
    provider           VARCHAR(20) NOT NULL,
    provider_user_id   BIGINT NOT NULL,
    external_object_id BIGINT NOT NULL,
    event_type         VARCHAR(40) NOT NULL,
    received_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_provider_events_received_at ON provider_events (received_at);
