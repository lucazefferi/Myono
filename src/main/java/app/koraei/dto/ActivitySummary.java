package app.koraei.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the activity list (RF-07).
 *
 * <p>A projection, not the entity: the list query selects only these columns, so a page of twenty
 * workouts never loads fields nobody is going to render. Values stay in their storage units and
 * are formatted by the view, keeping the same numbers available to the JSON API unchanged.
 *
 * @param distanceMeters   total distance, or {@code null} for sports that record none
 * @param paceSecondsPerKm average pace; null when there is no distance to divide by
 * @param trainingLoad     TRIMP score, null when the session had no heart-rate data
 */
public record ActivitySummary(
        UUID id,
        Instant startTime,
        String sportType,
        Integer durationSeconds,
        Double distanceMeters,
        Double paceSecondsPerKm,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Double trainingLoad,
        Integer calories) {
}
