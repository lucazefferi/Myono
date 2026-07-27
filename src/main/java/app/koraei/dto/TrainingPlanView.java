package app.koraei.dto;

import java.util.List;

/**
 * The athlete's routine, as the templates read it.
 *
 * <p>A record tree rather than the entities: {@code open-in-view} is off, so an entity in a
 * template fails the moment it touches a lazy field, and a view holding only records cannot write
 * anything by accident (spec §4.4).
 *
 * @param name what the athlete called it
 * @param days its days, in the order they were arranged
 */
public record TrainingPlanView(String name, List<PlanDayView> days) {

    /** True when there is a plan but nothing in it yet — the card says so instead of showing blank. */
    public boolean isEmpty() {
        return days.isEmpty();
    }

    /** Total exercises across every day, for the one-line summary on the dashboard card. */
    public int exerciseCount() {
        return days.stream().mapToInt(day -> day.exercises().size()).sum();
    }
}
