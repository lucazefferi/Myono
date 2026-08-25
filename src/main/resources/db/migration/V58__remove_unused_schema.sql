-- Remove only schema objects that are proven unused without discarding user-entered data.
--
-- V14 shipped a wrist input on /goals and UserService persisted it. The input disappeared when the
-- circumference fields moved to the profile, but the values already collected remained. Production
-- therefore legitimately contains non-null wrist_cm rows. Keep that historical data: it is no longer
-- writable through the application, and deleting it needs an explicit retention decision rather than
-- a startup migration.

-- V1 created this Timescale continuous aggregate as a speculative optimisation. No runtime query
-- reads it; keeping it means refresh work and derived storage with no product benefit. Raw telemetry
-- and activity summaries remain the sources used by the application.
DROP MATERIALIZED VIEW IF EXISTS daily_activity_stats;
