CREATE TABLE health_request_limits (
    user_id       UUID NOT NULL,
    scope         VARCHAR(16) NOT NULL,
    window_start  TIMESTAMPTZ NOT NULL,
    request_count SMALLINT NOT NULL,
    PRIMARY KEY (user_id, scope, window_start),
    CONSTRAINT chk_health_request_limit_scope CHECK (scope ~ '^[a-z]{1,16}$'),
    CONSTRAINT chk_health_request_limit_count CHECK (request_count BETWEEN 1 AND 100)
);

CREATE INDEX idx_health_request_limits_expiry ON health_request_limits (window_start);
