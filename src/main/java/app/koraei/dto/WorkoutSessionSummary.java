package app.koraei.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One past workout, as the history list shows it.
 *
 * <p>Deliberately not {@link WorkoutSessionView}: the list renders dozens of rows and needs none of
 * the exercises, sets or cached AI text those carry. The counts are computed once here, on the way
 * out of the service, rather than by the template walking a tree per row.
 *
 * @param finishedAt      null when the workout was started and never closed — which is a normal
 *                        thing to see in a list, not a broken row
 * @param deviatedCount   how many exercises were actually trained differently from the plan
 * @param hasNotes        whether the athlete wrote anything, so the row can say there is more to read
 */
public record WorkoutSessionSummary(UUID id, String planName, Instant startedAt, Instant finishedAt,
        long completedSets, long totalSets, long deviatedCount, boolean hasNotes) {

    public boolean isFinished() {
        return finishedAt != null;
    }

    /** True when the workout has nothing logged against it at all. */
    public boolean isEmpty() {
        return totalSets == 0;
    }
}
