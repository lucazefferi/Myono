package app.koraei.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * One day the athlete trained, and everything they did on it.
 *
 * <p>The last-session card is built out of these. It used to be built out of disciplines — the
 * newest workout in each sport — and the athlete reported that from his phone: what he wanted was
 * the last day he trained, whole, and behind one control the day before it. A day is how somebody
 * remembers their training. "Corsa, and before that Wednesday, when I did weights and a walk" is a
 * sentence; "the newest run and the newest gym session" is a database query.
 *
 * <p>The date is the athlete's own local date, worked out where the time zone is known — see
 * {@code LastSessionsService}. A workout at 00:30 in Rome is a Tuesday to them and a Monday in UTC,
 * and grouping by the wrong one splits a day in half on the card.
 *
 * @param day      the local date these workouts fall on
 * @param sessions what was done that day, newest first
 */
public record TrainingDay(LocalDate day, List<LastSessionCard> sessions) {

    /** How many workouts the day holds, for the control that says what it is hiding. */
    public int count() {
        return sessions.size();
    }
}
