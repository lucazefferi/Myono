package app.myono.dto;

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
 * <p>And the races finished on it (04/10, <i>«le gare completate devono apparire in allenamenti
 * (rinominare in attività recenti)»</i>): a Sunday of a half marathon is a day of the card even when
 * no watch recorded it, and the race is drawn first, as the thing the day is remembered for.
 *
 * @param day      the local date these workouts fall on
 * @param sessions what was done that day, newest first
 * @param races    the races and tests that ended that day, in the order they were marked
 */
public record TrainingDay(LocalDate day, List<LastSessionCard> sessions, List<FinishedRace> races) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public TrainingDay {
        races = races == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(races));
        sessions = sessions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sessions));
    }

    /** How many activities the day holds, races included, for the control that says what it is hiding. */
    public int count() {
        return sessions.size() + races.size();
    }
}
