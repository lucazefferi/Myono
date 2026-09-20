package app.hybrx.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One schedule, as the templates read it.
 *
 * <p>A record tree rather than the entities: {@code open-in-view} is off, so an entity in a template
 * fails the moment it touches a lazy field, and a view holding only records cannot write anything by
 * accident (spec §4.4).
 *
 * <p>Purely a template's shape — how many exercises, how many sets — with no notion of progress.
 * Since V12 that belongs to a {@code WorkoutSessionView}: what happened is a different question
 * from what was planned, asked of a different table.
 *
 * @param totalSets how many sets this schedule holds in total, for the library card
 */
public record TrainingPlanView(UUID id, String name, String summary,
        List<PlanExerciseView> exercises, long totalSets, Instant updatedAt) {

    /** Vero quando Hybrx ha scritto anche il perché: sulle altre schede non c'è nessun perché. */
    public boolean hasSummary() {
        return summary != null && !summary.isBlank();
    }

    /** True when the schedule exists but has nothing in it — the card says so instead of blank. */
    public boolean isEmpty() {
        return exercises.isEmpty();
    }
}
