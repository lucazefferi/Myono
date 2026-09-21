-- Two rules the health pilot was missing, both of them "every row belongs to an athlete".

-- 1. The rate-limit counters had no owner. They are keyed by user_id and nothing removed them when
--    the account went: they survived deletion until some later request happened to purge the hour.
--    Orphans first, because a foreign key cannot be added over rows that already break it.
DELETE FROM health_request_limits
WHERE user_id NOT IN (SELECT id FROM users);

ALTER TABLE health_request_limits
    ADD CONSTRAINT fk_health_request_limits_owner
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

-- 2. The consent to read health data was a checkbox in the page and nothing else: the server
--    accepted an upload whether or not it had ever been ticked, and afterwards nobody could say
--    when the athlete had agreed. Article 7(1) asks the controller to be able to demonstrate it,
--    and on article 9 data that is not a formality. One row per athlete and scope, written when
--    they ask for a read and deleted when they erase that source - withdrawal has to be as easy as
--    giving, and here it is the same button that erases the data.
CREATE TABLE health_consents (
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scope      VARCHAR(16) NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, scope),
    CONSTRAINT chk_health_consent_scope CHECK (scope IN ('steps', 'workouts'))
);
