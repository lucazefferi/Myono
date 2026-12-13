SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '5min';

-- V288__a_run_paces_itself.sql
--
-- docs/DECISIONI.md 2026-12-13 (8). Two things, both about the series of a workout.
--
-- 1. The phone's series of 13/12 go, so the phone sends them again. Garmin Connect writes to Apple Health and Health
--    Connect the distance and the steps in chunks of minutes; the app spread them evenly, and the server stored a pace
--    and a cadence that were flat steps, not readings. From this release HealthSeriesService drops a speed, a cadence or
--    a power made of chunks (madeOfChunks). Only the phone's series that carry a speed or a cadence are deleted - before
--    the build of 13/12 the phone sent the heart rate alone, which stays - and never one on a workout that also has a
--    .FIT or a provider of its own, whose series may be that one.
--
-- 2. activities.series_from_live: the series on this workout is the pace and the distance Myono's own live recording
--    measured (LiveWorkoutService). A device's series that arrives later is joined to it second by second
--    (TelemetryIntake.joined), where any other series is never replaced.
--
-- Chi cancella da qui: le serie cancellate sono letture del telefono, e il telefono le rimanda alla prossima apertura
-- dell'app (TelemetryQueryRepository.wantingSeries le chiede: l'allenamento non ha più campioni). La colonna cade con
-- l'allenamento, come series_from_photo.
--
-- Niente dati personali in questa migrazione: una cancellazione per regola e una colonna.

DELETE FROM telemetry_samples t
USING activities a
WHERE t.activity_id = a.id
  AND t.user_id = a.user_id
  AND NOT a.series_from_photo
  AND EXISTS (SELECT 1 FROM activity_sources s
              WHERE s.activity_id = a.id AND s.user_id = a.user_id
                AND s.provider IN ('HEALTHKIT', 'HEALTH_CONNECT'))
  AND NOT EXISTS (SELECT 1 FROM activity_sources s
                  WHERE s.activity_id = a.id AND s.user_id = a.user_id
                    AND s.provider NOT IN ('HEALTHKIT', 'HEALTH_CONNECT', 'IN_APP', 'MANUAL', 'PHOTO'))
  AND EXISTS (SELECT 1 FROM telemetry_samples p
              WHERE p.activity_id = a.id AND p.user_id = a.user_id
                AND (p.speed_m_s IS NOT NULL OR p.cadence IS NOT NULL));

ALTER TABLE activities ADD COLUMN series_from_live BOOLEAN NOT NULL DEFAULT FALSE;
