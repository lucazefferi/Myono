package app.koraei.dto;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;


/**
 * The athlete's week as seven columns, and one honest sentence about how it is going.
 *
 * <p>Asked for by Davide, who drew it: seven columns like the seven-day chart under it, the weekday
 * beneath each one, the planned discipline above it, and a mark saying what became of it — a green
 * tick for a session done, a red cross for one that was not. The card it replaces said only what was
 * missing, in a paragraph, and he was right that this is the same information in a shape you can read
 * without reading.
 *
 * <p><b>Everything here is arithmetic.</b> No completion is spent building it: it is the athlete's own
 * planned sessions, their own workouts, and a subtraction. That matters for where it sits — first on
 * the page — because a card that costs nothing can be drawn every time without a budget guarding it.
 *
 * <p><b>It draws the week; it does not judge it.</b> It used to do both, from its own count of
 * planned rows done, missed and outstanding — and that count disagreed on screen with the one the
 * card below made from the athlete's weekly targets: <i>"hai saltato qualcosa"</i> over <i>"la
 * settimana e' completa"</i>. A session moved from Thursday to Friday is a broken row and a met
 * target, so only one of the two could be the verdict, and it is the one about targets. It lives on
 * {@link NextWorkout}; the counters that fed the other one are gone rather than left to rot.
 *
 * <p>What is left here is the record: which day had what on it, and what became of it.
 */
public record WeekAtAGlance(List<Day> days) {

    /**
     * What became of a day.
     *
     * <p>One mark per day, not one per session — reported, and the report was blunt: "la spunta deve
     * essere una sola non una per ogni attività". A column forty pixels wide with three ticks stacked
     * in it is not a summary of a day, it is a list with no room to be one, and it made a Wednesday
     * with a gym session recorded twice look like two different failures.
     */
    public enum State {
        /** Something was trained. A tick. */
        DONE,
        /** Something was planned, the day is spent, and it did not happen. A cross. */
        MISSED,
        /** Planned, and the day is still ahead. */
        AHEAD,
        /** Nothing planned and nothing done. */
        REST
    }

    /**
     * One discipline on a day, and whether it happened.
     *
     * <p>The day carries one mark and it always will - a column forty pixels wide has room for one.
     * But one mark cannot answer the question an athlete actually asks of a day with three things
     * written on it, and the question arrived in exactly those words: <em>"venerdì avevo in
     * programma corda ma ho fatto palestra e camminata, lui le ha rilevate correttamente ma mi
     * spunta la corsa anche come fatta, quando non l'ho fatta."</em> He was right. The day was a
     * day that happened, so it took a tick, and under the tick sat three names with nothing to tell
     * them apart - two done and one not.
     *
     * <p>So the mark stays one per day and the names carry their own fate: the ones that did not
     * happen are struck through. Nothing is added to the column, and the day stops claiming credit
     * for a session that never took place.
     *
     * @param name   the discipline's message suffix, so the template names it in the athlete's
     *               language rather than the database's
     * @param missed true when this discipline was planned for the day and did not happen - skipped
     *               on purpose, or the day went by without it. A discipline still ahead is not
     *               missed: there is nothing to strike through yet
     * @param km     the kilometres planned for it that day, already written the way the athlete
     *               writes them, or null where the plan carried no distance. Asked for looking at
     *               the strip: <i>"nelle corse ci va messo quanti km sono previsti"</i> - "Corsa" on
     *               a Tuesday and "Corsa" on a Sunday are the same word for seven kilometres and
     *               twenty-one, and the column had no way to tell them apart. Summed when a day
     *               carries two of the same discipline, because the column is one line per
     *               discipline and the athlete is going to run both of them
     */
    public record Sport(String name, boolean missed, java.math.BigDecimal km) {

        /** Nothing to print rather than an empty span: a session in minutes has no distance. */
        public boolean hasKm() {
            return km != null && km.signum() > 0;
        }

        /**
         * The figure, written the way the athlete writes distances everywhere else.
         *
         * <p>Formatted here rather than in the service because the athlete's language is a property
         * of the request, not of the week: the same seven columns are "7,5" for one of them and
         * "7.5" for another. It borrows {@link PlannedSessionView#kilometres} rather than rounding
         * again — one rule for "7" and "7,5", in one place.
         */
        public String kmLabel(Locale locale) {
            return PlannedSessionView.kilometres(km, locale);
        }
    }

    /**
     * One column: a day, one mark, and what the day was for.
     *
     * @param sports the disciplines on the day, in the athlete's own words and each named once. A
     *     day with two gym sessions on it is still a day of "pesi": the strip answers what the day
     *     was for, and the count belongs to the history card that has room for it
     */
    public record Day(LocalDate day, List<Sport> sports, State state) {

        public boolean isRest() {
            return state == State.REST;
        }

        public boolean isDone() {
            return state == State.DONE;
        }

        public boolean isMissed() {
            return state == State.MISSED;
        }

        public boolean isToday(LocalDate today) {
            return day.equals(today);
        }

        public boolean isPast(LocalDate today) {
            return day.isBefore(today);
        }

        /** The modifier the column takes, straight from the state. */
        public String stateClass() {
            return "day-" + state.name().toLowerCase(Locale.ROOT);
        }

        /** "lun", "mar" — the athlete's own language, from their locale rather than message keys. */
        public String dayName(Locale locale) {
            return day.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale);
        }
    }

    /**
     * Nothing planned and nothing done: there is no week here to draw.
     *
     * <p>Read off the columns themselves rather than from a separate tally. It is the same
     * condition it always was — a day with nothing planned and nothing recorded is a REST column,
     * so seven of them is an empty week — and one fewer number that can fall out of step with what
     * is on screen.
     */
    public boolean isEmpty() {
        return days.stream().allMatch(day -> day.state() == State.REST);
    }

}
