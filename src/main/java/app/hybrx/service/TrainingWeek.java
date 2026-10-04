package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * The week, and there is only one: Monday to Sunday.
 *
 * <p>Reported from production, and reported as a "NO!": the application kept counting a week as the
 * seven days ending today. On a Saturday that made "this week" run from the previous Sunday, so an
 * athlete who had all but finished a Monday-to-Sunday week was told what he still owed against a
 * window that had swallowed half of the week before — and the coach proposed a fresh week starting
 * tomorrow, cutting across the Sunday that was still to come.
 *
 * <p>A rolling window is the right shape for exactly one figure in this application, the acute load
 * ratio, and it is the wrong shape for everything an athlete <em>plans</em>. Somebody who says "three
 * runs a week" means Monday to Sunday; they close a week and they start a new one, and the day of the
 * week is what tells them where they stand. So the calendar week is stated once, here, and every
 * surface that plans, judges or reports a week reads it from this class rather than doing its own
 * arithmetic with {@code minusDays(6)}.
 *
 * <p>A record of the two dates rather than a bag of static methods, because the two boundaries travel
 * together: nearly every bug in this area has been a Monday computed in one place and a Sunday in
 * another.
 */
record TrainingWeek(LocalDate monday, LocalDate sunday) {

    /**
     * How many days a window has to have left before it is worth planning into.
     *
     * <p>On a Saturday the week has Sunday left in it, and a "week of training" built for one day is
     * not a week — the athlete asking for a plan on Saturday is asking about the week that starts on
     * Monday. Two is the line: Friday can still be given a weekend, Saturday cannot be given a week.
     */
    private static final int LEAST_DAYS_WORTH_PLANNING = 2;

    /** The Monday-to-Sunday week that the given day falls in. */
    static TrainingWeek containing(LocalDate day) {
        LocalDate monday = day.with(DayOfWeek.MONDAY);
        return new TrainingWeek(monday, monday.plusDays(6));
    }

    /** The one after it. */
    TrainingWeek next() {
        return new TrainingWeek(monday.plusDays(7), sunday.plusDays(7));
    }

    /**
     * The last day on which the coach may change a planned session: the Sunday of next week.
     *
     * <p>Until 04/10 it was this Sunday, which on a Sunday evening is today. Luca, at 20:06 on a
     * Sunday, asked to swap tomorrow's intervals with Wednesday's easy run and was told «la settimana
     * del 5 ottobre è già chiusa». The agenda page would have moved the session without a word, and
     * the coach could see it, with its id, among next week's sessions in {@code getPlannedTraining}.
     * This week and next is that same horizon. It is also where a week written at the weekend lands
     * ({@link #planningWindow}).
     */
    static LocalDate lastDayTheCoachChanges(LocalDate today) {
        return containing(today).next().sunday();
    }

    /** Which day of the week today is, 1 for Monday through 7 for Sunday. */
    static int dayNumber(LocalDate today) {
        return today.getDayOfWeek().getValue();
    }

    /** Days of this week still to come, today included: 7 on Monday, 1 on Sunday. */
    int daysLeft(LocalDate today) {
        return (int) ChronoUnit.DAYS.between(today, sunday) + 1;
    }

    /**
     * Days that could still be planned into: tomorrow through Sunday.
     *
     * <p>One fewer than {@link #daysLeft}, and the difference is the whole point — today is a day the
     * athlete is already standing in, not a day to schedule. Two on Friday, one on Saturday, none on
     * Sunday.
     */
    int daysToPlanInto(LocalDate today) {
        return daysLeft(today) - 1;
    }

    /**
     * Whether the week is finished for planning purposes.
     *
     * <p>True on Saturday and Sunday. Not "Sunday only", because the question this answers is "is
     * there enough week left to plan into", and one day is not — which is exactly the situation
     * Davide reported from: asking for a plan on the Saturday, and meaning the week that starts on
     * Monday.
     */
    boolean isClosing(LocalDate today) {
        return daysToPlanInto(today) < LEAST_DAYS_WORTH_PLANNING;
    }

    /**
     * The stretch of days a plan asked for today should cover.
     *
     * <p>Monday through Friday it is the rest of this week, starting tomorrow — planning today is
     * planning a day the athlete is already standing in. From Saturday it is the whole of next week,
     * Monday to Sunday, which is what somebody asking for a plan at the weekend is asking for and
     * what Davide asked for in as many words: "programmare la nuova settimana a partire da lunedì".
     */
    static Window planningWindow(LocalDate today) {
        TrainingWeek thisWeek = containing(today);
        if (thisWeek.isClosing(today)) {
            TrainingWeek nextWeek = thisWeek.next();
            return new Window(nextWeek.monday(), nextWeek.sunday(), true);
        }
        return new Window(today.plusDays(1), thisWeek.sunday(), false);
    }

    /**
     * The days a proposal may use, and whether they are this week's or next week's.
     *
     * <p>The flag is not a detail of presentation: a plan for the rest of this week has to subtract
     * what has already been trained, and a plan for next week starts from nothing. The two are
     * different requests and the coach is told which one it is being asked.
     */
    record Window(LocalDate from, LocalDate to, boolean nextWeek) {

        /** How many days it covers, both ends included. */
        int days() {
            return (int) ChronoUnit.DAYS.between(from, to) + 1;
        }

        /** Whether a day the athlete dragged a session onto is inside the window. */
        boolean covers(LocalDate day) {
            return day != null && !day.isBefore(from) && !day.isAfter(to);
        }
    }
}
