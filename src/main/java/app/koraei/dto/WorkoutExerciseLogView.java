package app.koraei.dto;

import java.util.List;
import java.util.UUID;

/**
 * One exercise as tracked in one session, and its logged sets.
 *
 * @param aiFeedback the coach's cached comment on this exercise's deviations, already rendered to
 *                   safe HTML — null until asked for, or when there is nothing to comment on
 */
public record WorkoutExerciseLogView(UUID id, String exerciseName, String note, String aiFeedback,
        List<WorkoutSetLogView> sets) {

    /** Whether anything in this exercise was actually done differently from the plan. */
    public boolean hasDeviation() {
        return sets.stream().anyMatch(WorkoutSetLogView::isDeviated);
    }
}
