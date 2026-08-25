-- Remove schema objects that the application has never used.
--
-- Historical Flyway migrations are intentionally left untouched: editing an already-applied
-- migration would break checksum validation on existing databases.

-- V14 added wrist_cm for a frame-size feature that was never implemented. The application has no
-- input, getter, setter or service path that can populate it. Refuse to discard unexpected data if
-- somebody ever wrote it manually or from an unreleased build; a failed deployment is safer than
-- silent health-data loss.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM users WHERE wrist_cm IS NOT NULL) THEN
        RAISE EXCEPTION 'Refusing to drop users.wrist_cm because non-null data exists';
    END IF;
END $$;

ALTER TABLE users DROP COLUMN wrist_cm;

-- V1 created this Timescale continuous aggregate as a speculative optimisation. No runtime query
-- reads it; keeping it means refresh work and derived storage with no product benefit. Raw telemetry
-- and activity summaries remain the sources used by the application.
DROP MATERIALIZED VIEW IF EXISTS daily_activity_stats;
