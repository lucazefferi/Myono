package app.koraei.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Everything the activity detail page shows above the charts (RF-08).
 *
 * <p>The telemetry itself is not in here: it is fetched separately by the browser from
 * {@code /api/activities/{id}/telemetry}, so the page renders immediately and the heavy series
 * arrive afterwards.
 *
 * @param heartRateZones time spent in each intensity band; empty when the session has no heart-rate data
 */
public record ActivityDetail(
        UUID id,
        Instant startTime,
        String sportType,
        Integer durationSeconds,
        Integer movingTimeSeconds,
        Double distanceMeters,
        Double paceSecondsPerKm,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Integer avgPowerWatts,
        Integer maxPowerWatts,
        Integer avgCadence,
        Double elevationGainMeters,
        Integer calories,
        Double trainingLoad,
        List<HeartRateZone> heartRateZones) {
}
