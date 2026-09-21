-- The service treats one canonical activity as having at most one observation from each provider.
-- V88 already enforced external-id ownership; this complementary constraint closes the concurrent
-- merge/legacy-snapshot race at the database boundary.
CREATE UNIQUE INDEX uq_activity_sources_activity_provider
    ON activity_sources (user_id, activity_id, provider);
