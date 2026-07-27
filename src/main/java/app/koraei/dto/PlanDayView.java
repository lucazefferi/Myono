package app.koraei.dto;

import java.util.List;
import java.util.UUID;

/**
 * One day of the routine.
 *
 * @param id        needed by the forms that add to or delete from this day
 * @param name      "Push", "Day 1", "Gambe"
 * @param exercises what to do that day, in order
 */
public record PlanDayView(UUID id, String name, List<PlanExerciseView> exercises) {
}
