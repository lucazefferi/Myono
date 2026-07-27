package app.koraei.dto;

import java.util.UUID;

/**
 * One line of the routine.
 *
 * @param reps text, not a number: real schedules say "8-10", "max", "30s per side"
 */
public record PlanExerciseView(UUID id, String name, Short sets, String reps,
        Short restSeconds, String notes) {

    /**
     * "4 × 8" — or just "4", or just "8", or nothing.
     *
     * <p>Assembled here rather than in the template because the interesting part is what happens
     * when a piece is missing, and a view deciding that ends up with a stray "×" on the page.
     */
    public String setsAndReps() {
        if (sets != null && reps != null) {
            return sets + " × " + reps;
        }
        if (sets != null) {
            return String.valueOf(sets);
        }
        return reps;
    }
}
