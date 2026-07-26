-- V1__init.sql
-- Initial schema for the AI Coach MVP (Appendix D of the functional/technical spec v1.0).
-- One PostgreSQL instance carries all three workloads: relational tables,
-- TimescaleDB for telemetry time-series and pgvector for the RAG memory (§5.2).

CREATE EXTENSION IF NOT EXISTS timescaledb;
CREATE EXTENSION IF NOT EXISTS vector;

-- ============================================================================
-- users
-- ============================================================================
CREATE TABLE users (
    id                UUID PRIMARY KEY,
    email             VARCHAR(320) NOT NULL,
    password_hash     VARCHAR(72) NOT NULL,
    role              VARCHAR(20) NOT NULL DEFAULT 'USER',
    display_name      VARCHAR(80) NOT NULL,
    birth_date        DATE,
    weight_kg         NUMERIC(5,2),
    height_cm         NUMERIC(5,2),
    max_hr            SMALLINT,
    goals             TEXT,
    health_consent_at TIMESTAMPTZ NOT NULL,
    enabled           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN'))
);
CREATE UNIQUE INDEX uq_users_email ON users (lower(email));

-- ============================================================================
-- activities
-- ============================================================================
CREATE TABLE activities (
    id                UUID PRIMARY KEY,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    source            VARCHAR(20) NOT NULL DEFAULT 'FIT_UPLOAD',
    external_id       VARCHAR(120),
    start_time        TIMESTAMPTZ NOT NULL,
    sport_type        VARCHAR(30) NOT NULL,
    duration_s        INTEGER,
    moving_time_s     INTEGER,
    distance_m        NUMERIC(10,1),
    avg_hr            SMALLINT,
    max_hr            SMALLINT,
    avg_pace_s_km     NUMERIC(6,1),
    avg_power_w       SMALLINT,
    max_power_w       SMALLINT,
    avg_cadence       SMALLINT,
    elevation_gain_m  NUMERIC(6,1),
    calories          INTEGER,
    training_load     NUMERIC(6,1),
    fit_file_path     VARCHAR(255),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_activities_user_time ON activities (user_id, start_time DESC);
CREATE UNIQUE INDEX uq_activities_dedup ON activities (user_id, source, external_id);

-- ============================================================================
-- import_jobs
-- ============================================================================
CREATE TABLE import_jobs (
    id                UUID PRIMARY KEY,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    original_filename VARCHAR(255) NOT NULL,
    stored_path       VARCHAR(255) NOT NULL,
    file_sha256       CHAR(64) NOT NULL,
    status            VARCHAR(15) NOT NULL DEFAULT 'PENDING',
    error_message     VARCHAR(500),
    attempts          SMALLINT NOT NULL DEFAULT 0,
    activity_id       UUID REFERENCES activities(id) ON DELETE SET NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at        TIMESTAMPTZ,
    finished_at       TIMESTAMPTZ,
    CONSTRAINT uq_jobs_user_hash UNIQUE (user_id, file_sha256),
    CONSTRAINT chk_jobs_status CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED', 'DUPLICATE'))
);
CREATE INDEX idx_jobs_pending ON import_jobs (created_at) WHERE status = 'PENDING';
CREATE INDEX idx_jobs_user ON import_jobs (user_id, created_at DESC);

-- ============================================================================
-- telemetry_samples - TimescaleDB hypertable, partitioned by time (§6.5).
-- Compact column types (SMALLINT/REAL) matter at ~400M rows.
-- ============================================================================
CREATE TABLE telemetry_samples (
    time         TIMESTAMPTZ NOT NULL,
    activity_id  UUID NOT NULL REFERENCES activities(id) ON DELETE CASCADE,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    hr           SMALLINT,
    pace_s_km    REAL,
    speed_m_s    REAL,
    power_w      SMALLINT,
    cadence      SMALLINT,
    altitude_m   REAL,
    distance_m   REAL
);
SELECT create_hypertable('telemetry_samples', 'time', chunk_time_interval => INTERVAL '7 days');
CREATE INDEX idx_ts_activity ON telemetry_samples (activity_id, time);
CREATE INDEX idx_ts_user_time ON telemetry_samples (user_id, time DESC);

-- Both FK columns have to be segmentby columns: TimescaleDB refuses to compress a
-- hypertable whose foreign keys it cannot enforce. user_id is functionally
-- determined by activity_id, so it adds no segment cardinality.
ALTER TABLE telemetry_samples SET (
    timescaledb.compress,
    timescaledb.compress_segmentby = 'activity_id, user_id',
    timescaledb.compress_orderby = 'time'
);
SELECT add_compression_policy('telemetry_samples', INTERVAL '30 days');

-- ============================================================================
-- ai_memory - long-term coach memory, searched by cosine similarity (§6.4).
-- HNSW index: no training phase, good recall, handles incremental inserts.
-- ============================================================================
CREATE TABLE ai_memory (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content    TEXT NOT NULL,
    embedding  VECTOR(1536) NOT NULL,
    source     VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_ai_memory_source CHECK (source IN ('INSIGHT', 'CHAT_NOTE', 'PROFILE'))
);
CREATE INDEX idx_ai_memory_embedding ON ai_memory
    USING hnsw (embedding vector_cosine_ops) WITH (m = 16, ef_construction = 64);
CREATE INDEX idx_ai_memory_user ON ai_memory (user_id, created_at DESC);

-- ============================================================================
-- chat_conversations / chat_messages
-- ============================================================================
CREATE TABLE chat_conversations (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title      VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE chat_messages (
    id                 UUID PRIMARY KEY,
    conversation_id    UUID NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    user_id            UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role               VARCHAR(10) NOT NULL,
    content            TEXT NOT NULL,
    prompt_tokens      INTEGER,
    completion_tokens  INTEGER,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_chat_messages_role CHECK (role IN ('USER', 'ASSISTANT'))
);
CREATE INDEX idx_chat_msgs_conv ON chat_messages (conversation_id, created_at);
CREATE INDEX idx_chat_msgs_user ON chat_messages (user_id, created_at);

-- ============================================================================
-- Daily continuous aggregate (§6.6): turns "compare these 30 days" queries
-- from O(samples) into O(days).
-- ============================================================================
CREATE MATERIALIZED VIEW daily_activity_stats WITH (timescaledb.continuous) AS
SELECT user_id,
       time_bucket('1 day', time) AS day,
       count(DISTINCT activity_id) AS activities,
       avg(hr) AS avg_hr,
       max(hr) AS max_hr
FROM telemetry_samples GROUP BY user_id, day
WITH NO DATA;

SELECT add_continuous_aggregate_policy('daily_activity_stats',
    start_offset => INTERVAL '3 days', end_offset => INTERVAL '1 hour',
    schedule_interval => INTERVAL '1 hour');
