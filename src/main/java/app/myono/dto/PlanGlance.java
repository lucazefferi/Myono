package app.myono.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The plan in progress at a glance, under the calendar of «Attività programmate» (19/12, Luca, from the mock after an app he
 * showed: «rendere il piano di allenamento più leggibile»): its name, when it ends and how many days are left, which week of
 * how many it is, one column per week as tall as the kilometres planned that week (the minutes, for a plan without any), and
 * what a week of it holds.
 *
 * @param title the plan's own name, or null and the page says its goal ({@code goal}, lowercase) or «Il tuo piano»
 * @param week the week of today, from 1
 * @param bars one per week of the plan, from the first
 * @param gyms the gym sessions of the current week
 * @param runs the runs of the current week
 * @param km the kilometres planned in the current week, rounded
 */
public record PlanGlance(UUID id, String title, String goal, LocalDate endsOn, long daysLeft, int week, int weeks,
        List<Bar> bars, int gyms, int runs, int km) {

    public PlanGlance {
        bars = bars == null ? null : Collections.unmodifiableList(new ArrayList<>(bars));
    }

    /** «28 feb 2027», in the page's language. */
    public String endsLabel(java.util.Locale locale) {
        return java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(endsOn);
    }

    /**
     * A week's column: its height in percent of the plan's biggest week, and whether it is behind today or today's.
     */
    public record Bar(int height, boolean done, boolean now) {
        /** The height to the nearest five, for the stylesheet's twenty-one steps: the CSP lets no style be written in the page. */
        public int step() {
            return Math.max(0, Math.min(100, Math.round(height / 5f) * 5));
        }
    }
}
