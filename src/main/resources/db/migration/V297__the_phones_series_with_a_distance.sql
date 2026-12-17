-- The phone's series that V295 missed (17/12, Luca: «È sempre uguale a prima...»). V295 marked as the phone's heart rate only the
-- series made of the heart rate alone; the ones read again after the 13/12 carry the distance and the height too (the chunks were
-- dropped, the rest kept), so they looked like a watch's, were never asked again (V296) and a screenshot did not join them.
--
-- Here the phone's series are recognised as V288 recognised them: a workout from Apple Health or Health Connect, with no file or
-- provider of its own. Only those without speed, cadence and power - the ones whose chunks were dropped: a series with a real pace
-- (an Apple Watch, or the live run's trail joined to the watch) is complete and stays as it is. series_phone_blocks stays false, so
-- the phone reads them again once (DECISIONI 2026-12-17 (4)).
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '5min';

UPDATE activities a
SET series_heart_from_phone = TRUE
WHERE a.start_time >= TIMESTAMPTZ '2026-12-01 00:00:00+00'
  AND NOT a.series_heart_from_phone
  AND NOT a.series_from_photo
  AND NOT a.series_from_live
  AND EXISTS (SELECT 1 FROM activity_sources s
              WHERE s.activity_id = a.id AND s.user_id = a.user_id
                AND s.provider IN ('HEALTHKIT', 'HEALTH_CONNECT'))
  AND NOT EXISTS (SELECT 1 FROM activity_sources s
                  WHERE s.activity_id = a.id AND s.user_id = a.user_id
                    AND s.provider NOT IN ('HEALTHKIT', 'HEALTH_CONNECT', 'IN_APP', 'MANUAL', 'PHOTO'))
  AND EXISTS (SELECT 1 FROM telemetry_samples t WHERE t.activity_id = a.id AND t.user_id = a.user_id)
  AND NOT EXISTS (SELECT 1 FROM telemetry_samples t
                  WHERE t.activity_id = a.id AND t.user_id = a.user_id
                    AND (t.speed_m_s IS NOT NULL OR t.cadence IS NOT NULL OR t.power_w IS NOT NULL));
