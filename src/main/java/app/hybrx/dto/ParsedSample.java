package app.hybrx.dto;

import java.time.Instant;

/**
 * One telemetry reading, normally one per second of activity.
 *
 * <p>Deliberately narrow: a FIT record can carry dozens of fields (temperature, device-specific
 * extensions), and this keeps the ones the product actually uses for charts, heart rate zones and
 * training load. Since 14/10 the three of the running dynamics are among them - vertical oscillation,
 * vertical ratio, ground contact time (Luca: «deve anche registrare oscillazione e rapporto verticale e
 * tempo di contatto»), each with its chart. At the volumes involved — a 30-minute run is ~1,750 rows, a year of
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
 * @param verticalOscillationMm how far the body rises and falls each step, millimetres
 * @param verticalRatio         the oscillation over the step length, percent
 * @param groundContactMs       how long the foot stays down each step, milliseconds
 */
public record ParsedSample(
        Instant time,
        Integer heartRate,
        Float speedMs,
        Float paceSecKm,
        Integer powerWatts,
        Integer cadence,
        Float altitudeM,
        Float distanceM,
        Float verticalOscillationMm,
        Float verticalRatio,
        Integer groundContactMs) {

    /** A reading without the running dynamics: Strava's streams, and a device that has none. */
    public ParsedSample(Instant time, Integer heartRate, Float speedMs, Float paceSecKm, Integer powerWatts,
            Integer cadence, Float altitudeM, Float distanceM) {
        this(time, heartRate, speedMs, paceSecKm, powerWatts, cadence, altitudeM, distanceM, null, null, null);
    }
}
