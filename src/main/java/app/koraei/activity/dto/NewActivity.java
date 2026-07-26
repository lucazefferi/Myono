package app.koraei.activity.dto;

import app.koraei.activity.model.Activity;
import app.koraei.activity.service.ActivityService;

import java.time.Instant;

/**
 * Everything needed to create an activity, passed across a module boundary.
 *
 * <p>The importer builds one of these and hands it to {@link ActivityService}; it never touches the
 * {@link Activity} entity or its repository directly (spec §4.4). Keeping the boundary at a plain
 * record is what would let the importer become a separate service one day without renegotiating
 * anything.
 *
 * <p>Note the absence of a user id field — the caller passes it separately, so it can only come
 * from the server-side security context and never from a decoded file.
 *
 * @param externalId      dedup key; the file's SHA-256 for manual uploads
 * @param source          where the activity came from, e.g. {@code FIT_UPLOAD}
 * @param storedFilePath  path of the original file relative to the storage root
 * @param trainingLoad    TRIMP score, or {@code null} when heart-rate data was missing
 */
public record NewActivity(
        Instant startTime,
        String sportType,
        Integer durationSeconds,
        Integer movingTimeSeconds,
        Double distanceMeters,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Double avgPaceSecondsPerKm,
        Integer avgPowerWatts,
        Integer maxPowerWatts,
        Integer avgCadence,
        Double elevationGainMeters,
        Integer calories,
        Double trainingLoad,
        String externalId,
        String source,
        String storedFilePath) {
}
