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
 * <p><b>And it is allowed to say good news.</b> The old card had one register, "what is missing", so a
 * week going well produced either silence or a complaint. Davide: <i>"non deve solo essere negativo e
 * dire cosa manca ma anche cose tipo 'sei a buon punto per completare la settimana programmata'"</i>.
 * The verdict below is an enum with five states and the encouraging ones are the common ones.
 */
public record WeekAtAGlance(List<Day> days, int done, int planned, int missed, int remaining,
        int daysLeft) {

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
     */
    public record Sport(String name, boolean missed) {}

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
     * How the week is going, as one of five things worth saying.
     *
     * <p>Ordered as the sentence would be read rather than as the arithmetic falls out, because the
     * order is the argument: nothing planned is a different conversation from behind, and finished is
     * a different one from on track.
     */
    public enum Verdict {
        /** Nothing written down for the week at all. */
        NOTHING_PLANNED,
        /** Every planned session done. */
        COMPLETE,
        /** Some done, the rest still ahead, and there are days enough for them. */
        ON_TRACK,
        /** Something was missed, but what is left still fits in the days that remain. */
        RECOVERABLE,
        /** More sessions left than days to do them in. */
        BEHIND
    }

    public boolean hasPlan() {
        return planned > 0;
    }

    /**
     * The reading of the week, computed rather than written.
     *
     * <p>"Behind" is the last thing checked and the narrowest: it means what is left cannot fit in the
     * days that remain, not merely that something was missed. An athlete who skipped Tuesday and has
     * Thursday, Friday and Saturday free is not behind — they have a session to move, and telling them
     * otherwise on a Wednesday is the failure this whole area was reported for.
     */
    public Verdict verdict() {
        if (!hasPlan()) {
            return Verdict.NOTHING_PLANNED;
        }
        if (remaining == 0) {
            return missed == 0 ? Verdict.COMPLETE : Verdict.RECOVERABLE;
        }
        if (remaining > daysLeft) {
            return Verdict.BEHIND;
        }
        return missed > 0 ? Verdict.RECOVERABLE : Verdict.ON_TRACK;
    }

    /** The message key for the verdict, so the wording lives in the bundle and not in Java. */
    public String verdictKey() {
        return "week.verdict." + verdict().name().toLowerCase(Locale.ROOT);
    }

    /** Nothing planned and nothing done: there is no week here to draw. */
    public boolean isEmpty() {
        return planned == 0 && done == 0;
    }

    /**
     * Sessions of the plan that were completed.
     *
     * <p>Not the number of workouts. Reported as "7 sedute su 3", which is what counting every
     * activity against a plan of three produces — and it reads as a fault, because it is one. The
     * sentence under the strip is about the plan, so both of its figures have to be about the plan.
     */
    public int doneOfPlan() {
        return Math.min(done, planned);
    }
}
