package app.koraei.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What was read off a photograph of a schedule, before any of it reaches the database.
 *
 * <p>Failure is a value rather than an exception, the same choice {@link ChatReply} and
 * {@link GymCoachReply} make: the athlete pointing a camera at a gym printout should be told "I
 * could not read that, try a straighter photo" and keep their schedule, not meet an error page
 * (spec §9.10).
 *
 * <p>Nothing here holds the image. The bytes are read from the upload, sent to the model and
 * dropped when the request ends — they are never written to disk and never stored in a column.
 *
 * @param exercises  what was recognised, in the order it appeared on the page; empty when nothing
 *                   was read
 * @param messageKey i18n key explaining why there is nothing; null on success
 */
public record ScannedSchedule(List<ScannedExercise> exercises, String messageKey) {

    public static ScannedSchedule read(List<ScannedExercise> exercises) {
        return new ScannedSchedule(List.copyOf(exercises), null);
    }

    public static ScannedSchedule unavailable(String messageKey) {
        return new ScannedSchedule(List.of(), messageKey);
    }

    /** True when the model answered and something usable came back. */
    public boolean isRead() {
        return messageKey == null && !exercises.isEmpty();
    }

    /** One exercise as it was printed on the page. */
    public record ScannedExercise(String name, List<ScannedSet> sets) {
    }

    /**
     * One set. Every field is optional because real schedules leave them out — "Panca piana 4x8"
     * says nothing about weight, and a bodyweight exercise never will.
     */
    public record ScannedSet(String reps, BigDecimal weightKg, Short restSeconds) {
    }
}
