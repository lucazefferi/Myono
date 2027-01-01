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
 * @param km      the kilometres they run in a week now, or null: what a plan that runs starts from
 * @param gymDays what the gym has on the days they named (29/12); {@link PlanAnswers#then} takes it, and nobody else keeps it
 */
public record PlanChange(Set<DayOfWeek> on, Integer total, Map<SportType, Integer> times, Integer minutes, Integer weeks,
        GymPlace place, boolean gym, Integer km, GymDays gymDays) implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final PlanChange NONE = new PlanChange(null, null, null, null, null, null, false, null);

    public PlanChange(Set<DayOfWeek> on, Integer total, Map<SportType, Integer> times, Integer minutes, Integer weeks,
            GymPlace place, boolean gym, Integer km) {
        this(on, total, times, minutes, weeks, place, gym, km, GymDays.NONE);
    }

    public PlanChange {
        gymDays = gymDays == null ? GymDays.NONE : gymDays;
        on = on == null || on.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(on));
        times = times == null || times.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(times));
    }

    public boolean isEmpty() {
        return on.isEmpty() && total == null && times.isEmpty() && minutes == null && weeks == null && place == null && !gym
                && km == null && gymDays.isEmpty();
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
                later.place != null ? later.place : place, gym || later.gym, later.km != null ? later.km : km);
    }

    /**
     * Where the sessions asked one sport at a time do not fit together, the ones just said stay and the ones of before give
     * way: «corri tre volte» and then «due palestre», in three days, is two gyms and a run.
     *
     * @param later what was just said, already in here
     * @param days  the days there are
     */
    public PlanChange favouring(PlanChange later, int days) {
        int most = total == null ? days : Math.min(days, total);
        if (sessions(times) <= most || later.times.isEmpty() && later.total == null) {
            return this;
        }
        return new PlanChange(on, later.total == null && total != null && sessions(later.times) > total ? null : total,
                later.times, minutes, weeks, place, gym, km, gymDays);
    }

    private static int sessions(Map<SportType, Integer> times) {
        return times.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** The same with other numbers for its sessions: what the plan has of the ones asked for. */
    public PlanChange withSessions(Integer inAll, Map<SportType, Integer> each) {
        return new PlanChange(on, inAll, each, minutes, weeks, place, gym, km, gymDays);
    }

    /** Whether these words ask for more sessions than the ones written, in all or of a sport. */
    public boolean asksMoreThan(PlanChange written) {
        return total != null && written.total != null && total > written.total
                || times.entrySet().stream().anyMatch(one -> one.getValue() > written.times.getOrDefault(one.getKey(), 0));
    }

    /** The same, with the words for who writes the gym sessions. */
    public PlanChange ofTheGym() {
        return new PlanChange(on, total, times, minutes, weeks, place, true, km, gymDays);
    }

    /** The same without what is asked of the gym sessions: with the athlete's own cards there is nobody to ask. */
    public PlanChange withoutTheGym() {
        return new PlanChange(on, total, times, null, weeks, null, false, km, gymDays);
    }

    /** The same without the days added: their page has them among the ticked ones now. */
    public PlanChange withoutOn() {
        return new PlanChange(null, total, times, minutes, weeks, place, gym, km);
    }

    /** The same without how many sessions: they were chosen again on their page. */
    public PlanChange withoutTimes() {
        return new PlanChange(on, null, null, minutes, weeks, place, gym, km);
    }

    /** The same without the days and how many: they were chosen again on their page, and those are the ones that count. */
    public PlanChange withoutDays() {
        return new PlanChange(null, null, null, minutes, weeks, place, gym, km);
    }
}
