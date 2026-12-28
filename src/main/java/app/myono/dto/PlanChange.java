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
 * @param times   sessions a week of a sport of the plan
 * @param minutes how long a gym session lasts, one of {@link GymBrief#MINUTES}, or null
 * @param weeks   how many weeks the plan has, or null
 * @param place   where they lift, or null
 * @param gym     whether the words ask something of the gym sessions: only then Myono writes the cards again with them
 */
public record PlanChange(Set<DayOfWeek> on, Map<SportType, Integer> times, Integer minutes, Integer weeks, GymPlace place,
        boolean gym) implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final PlanChange NONE = new PlanChange(null, null, null, null, null, false);

    public PlanChange {
        on = on == null || on.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(on));
        times = times == null || times.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(times));
    }

    public boolean isEmpty() {
        return on.isEmpty() && times.isEmpty() && minutes == null && weeks == null && place == null && !gym;
    }
}
