package app.koraei.dto;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

import app.koraei.model.SportType;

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
     * What became of one session on one day.
     *
     * <p>Three states and no more. "Skipped on purpose" and "the day passed with nothing recorded"
     * are different facts elsewhere in this application — the agenda keeps them apart, deliberately —
     * but on a strip seven columns wide they are one mark: the session did not happen.
     */
    public enum State {
        /** Trained. A tick. */
        DONE,
        /** Planned, the day is gone, and it did not happen. A cross. */
        MISSED,
        /** Planned, and the day is still ahead. */
        AHEAD
    }

    /**
     * One session in one column.
     *
     * @param sport the discipline, for its own short name — "corsa", "pesi", "camminata"
     * @param state what became of it
     */
    public record Cell(SportType sport, State state) {

        /** The i18n key suffix, so the template names no sport of its own. */
        public String sportSuffix() {
            return sport.name().toLowerCase(Locale.ROOT);
        }

        public boolean isDone() {
            return state == State.DONE;
        }

        public boolean isMissed() {
            return state == State.MISSED;
        }

        /** The modifier the column's mark takes, straight from the state. */
        public String stateClass() {
            return "cell-" + state.name().toLowerCase(Locale.ROOT);
        }
    }

    /** One column: a day, and whatever is on it. */
    public record Day(LocalDate day, List<Cell> cells) {

        public boolean isRest() {
            return cells.isEmpty();
        }

        public boolean isToday(LocalDate today) {
            return day.equals(today);
        }

        public boolean isPast(LocalDate today) {
            return day.isBefore(today);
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
}
