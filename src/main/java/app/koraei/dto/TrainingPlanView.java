package app.koraei.dto;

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
 * @param completedSets how many sets are ticked, for the progress line
 * @param totalSets     how many there are in total
 */
public record TrainingPlanView(UUID id, String name, List<PlanExerciseView> exercises,
        long completedSets, long totalSets, Instant updatedAt) {

    /** True when the schedule exists but has nothing in it — the card says so instead of blank. */
    public boolean isEmpty() {
        return exercises.isEmpty();
    }

    /** Whole percent done, for the bar. Zero sets reads as zero rather than dividing by nothing. */
    public int progressPercent() {
        return totalSets == 0 ? 0 : (int) Math.round(completedSets * 100.0 / totalSets);
    }

    /**
     * The bar's width as a class name, not a style attribute.
     *
     * <p>{@code style-src 'self'} forbids inline styles, so a {@code th:style} width is dropped by
     * the browser without a word — the same trap that silently flattened the volume chart. Rounded
     * to the nearest five so twenty-one classes cover every value.
     */
    public String progressClass() {
        return "bar-" + (Math.round(progressPercent() / 5.0) * 5);
    }
}
