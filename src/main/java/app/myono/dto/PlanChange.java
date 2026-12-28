package app.myono.dto;

import app.myono.model.GymPlace;
import app.myono.model.SportType;
import java.io.Serializable;
import java.time.DayOfWeek;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * What the athlete asked to change in the plan itself, under the proposal (28/12, «Cambia qualcosa: scrivilo o dillo»), in a
 * closed form like {@link PlanWishes}, which holds the rules of the week: here is what the two questions had answered.
 *
 * @param on      weekdays they can train too
 * @param total   workouts a week in all, or null: at most the days they have
 * @param times   sessions a week of a sport of the plan
 * @param minutes how long a gym session lasts, one of {@link GymBrief#MINUTES}, or null
 * @param weeks   how many weeks the plan has, or null
 * @param place   where they lift, or null
 * @param gym     whether the words ask something of the gym sessions: only then Myono writes the cards again with them
 */
public record PlanChange(Set<DayOfWeek> on, Integer total, Map<SportType, Integer> times, Integer minutes, Integer weeks,
        GymPlace place, boolean gym) implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final PlanChange NONE = new PlanChange(null, null, null, null, null, null, false);

    public PlanChange {
        on = on == null || on.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(on));
        times = times == null || times.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(times));
    }

    public boolean isEmpty() {
        return on.isEmpty() && total == null && times.isEmpty() && minutes == null && weeks == null && place == null && !gym;
    }

    /** What was asked before, and then this: where they disagree the last word wins. {@code off} is what it took back. */
    public PlanChange then(PlanChange later, Set<DayOfWeek> off) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        days.addAll(on);
        days.removeAll(off);
        days.addAll(later.on);
        Map<SportType, Integer> all = new EnumMap<>(SportType.class);
        all.putAll(times);
        all.putAll(later.times);
        return new PlanChange(days, later.total != null ? later.total : total, all,
                later.minutes != null ? later.minutes : minutes, later.weeks != null ? later.weeks : weeks,
                later.place != null ? later.place : place, gym || later.gym);
    }

    /** The same without the days and how many: they were chosen again on their page, and those are the ones that count. */
    public PlanChange withoutDays() {
        return new PlanChange(null, null, times, minutes, weeks, place, gym);
    }
}
