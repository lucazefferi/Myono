package app.aicoach.importer.fit;

import java.time.Instant;

/**
 * One telemetry reading, normally one per second of activity.
 *
 * <p>Deliberately narrow: a FIT record can carry dozens of fields (running dynamics, temperature,
 * device-specific extensions), and this keeps the seven the product actually uses for charts, heart
 * rate zones and training load. At the volumes involved — a 30-minute run is ~1,750 rows, a year of
 * training half a million — storing fields nobody reads is not free.
 *
 * <p>GPS coordinates are intentionally absent: the MVP has no map feature. Adding them later is an
 * additive migration (spec §6.5).
 *
 * @param time        timestamp of the reading (UTC)
 * @param heartRate   bpm
 * @param speedMs     speed in metres per second
 * @param paceSecKm   pace in seconds per kilometre, derived from speed
 * @param powerWatts  instantaneous power
 * @param cadence     steps or revolutions per minute
 * @param altitudeM   altitude in metres
 * @param distanceM   cumulative distance from the start
 */
public record ParsedSample(
        Instant time,
        Integer heartRate,
        Float speedMs,
        Float paceSecKm,
        Integer powerWatts,
        Integer cadence,
        Float altitudeM,
        Float distanceM) {
}
