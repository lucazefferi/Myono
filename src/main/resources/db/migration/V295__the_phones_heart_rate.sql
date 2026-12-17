-- activities.series_heart_from_phone (V295): the series of this workout holds the heart rate read by the phone from Apple Health or
-- Health Connect (17/12). That battito is only a battito: until now it took the workout's whole place, and a screenshot of
-- the watch's charts or a .FIT uploaded afterwards answered «already there» - Luca, 16/12: «Perché di nuovo non mostra i
-- grafici importati?». Now a screenshot keeps it and adds its other lines, and a .FIT replaces it (TelemetryIntake).
--
-- The rows already written since the phone's heart rate arrived (05/12) are found by their shape: a series with the heart
-- rate and nothing else, not rebuilt from a photo. A heart-rate-only series from a .FIT (a gym session with a strap) is
-- marked too, and that is harmless: a .FIT or a screenshot may then add to it, which is what they are for.
SET LOCAL lock_timeout = '5s';

ALTER TABLE activities ADD COLUMN series_heart_from_phone BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE activities a
SET series_heart_from_phone = TRUE
WHERE a.start_time >= TIMESTAMPTZ '2026-12-01 00:00:00+00'
  AND NOT a.series_from_photo
  AND NOT a.series_from_live
  AND EXISTS (SELECT 1 FROM telemetry_samples t
              WHERE t.activity_id = a.id AND t.user_id = a.user_id AND t.hr IS NOT NULL)
  AND NOT EXISTS (SELECT 1 FROM telemetry_samples t
                  WHERE t.activity_id = a.id AND t.user_id = a.user_id
                    AND (t.pace_s_km IS NOT NULL OR t.speed_m_s IS NOT NULL OR t.power_w IS NOT NULL
                         OR t.cadence IS NOT NULL OR t.altitude_m IS NOT NULL OR t.distance_m IS NOT NULL));
