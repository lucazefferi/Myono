-- V5__telemetry_retention.sql
-- Stop storing every second of every workout for ever.
--
-- WHY THIS IS SAFE, which is the whole basis of the choice: the original .FIT
-- file is kept indefinitely (FitFileStorage, spec §7.7, §3.3). Dropping old
-- telemetry_samples rows therefore deletes no data an athlete could not get back
-- - it evicts a cache whose source is still on disk, and re-importing is
-- idempotent because every job is deduplicated by content hash. Without that
-- property a policy this aggressive would be indefensible.
--
-- WHY 13 MONTHS. Measured cost is ~210 bytes per sample including indexes, so a
-- one-hour session at 1 Hz costs about 750 kB in the database against roughly
-- 200 kB for the .FIT that contained it - the derived data is four times its own
-- source. An athlete training five times a week generates about 196 MB of samples
-- a year. Unbounded, that is the dominant cost of the whole product.
--
-- Thirteen rather than twelve is deliberate: at twelve months exactly, last
-- year's race is deleted in the very week an athlete compares it with this
-- year's. The extra month covers the comparison that matters most.
--
-- WHAT SURVIVES. Everything except the second-by-second series: the activities
-- row (duration, distance, average and maximum heart rate, power, elevation,
-- training load), the daily_activity_stats aggregate that long-term trends are
-- drawn from, and the .FIT file itself, which is included in every GDPR export.
--
-- NEXT STEP, deliberately not taken here. The better design keeps a 5-second
-- rollup between 90 days and 13 months, so old sessions still draw a chart: a
-- continuous aggregate plus retention on the raw table, and reads that union the
-- two. That needs a real TimescaleDB instance to validate - reads, chunk
-- boundaries, and the aggregate refresh - and this environment has none. Shipping
-- an untested data-deleting migration to save a chart would be the wrong trade,
-- so the simple version goes first and the rollup follows once it can be tested.

DO $$
BEGIN
    -- The policy needs TimescaleDB. Guarded rather than assumed so the schema
    -- still applies on plain PostgreSQL, which is how the application is run
    -- locally when the extension is unavailable. Without the guard this migration
    -- fails at startup and takes the whole application with it.
    IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'timescaledb') THEN
        PERFORM add_retention_policy('telemetry_samples', INTERVAL '13 months',
                                     if_not_exists => TRUE);
        RAISE NOTICE 'Retention policy applied: telemetry_samples older than 13 months are dropped.';
    ELSE
        RAISE NOTICE 'TimescaleDB not installed; telemetry retention not applied. '
                     'Samples will accumulate without limit - see V5 for why this matters.';
    END IF;
END
$$;
