package app.koraei.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One line of the athlete's training history, whatever kind of training it was.
 *
 * <p>"Storico allenamenti" listed gym sessions and nothing else. Everything the athlete had run,
 * ridden or swum — every workout Strava pushed in and every FIT file they uploaded — lived on a
 * different page that was not in the menu. So an athlete who had run four times that week opened
 * their history and saw only the barbell work, and reasonably concluded the runs had not been
 * recorded.
 *
 * <p>They had been. The two kinds of workout are stored in two tables, for good reasons — a gym
 * session is a set-by-set log against a schedule, an imported activity is a stream of samples with
 * a pace — and the page had simply been built over one of them. History is not a table; it is what
 * the athlete did, in the order they did it.
 *
 * <p>So: one row shape covering both, with the fields each kind happens to have and nulls where it
 * has none. Deliberately thin. It carries what a list line shows and where to go for the rest,
 * because the two detail pages stay as they are — a set log and a pace chart are different things
 * to read, and merging those would be merging the wrong thing.
 *
 * @param kind      which of the two this is, and therefore where the link goes
 * @param id        the row's own id in its own table
 * @param when      when the workout started
 * @param label     the schedule's name, or the athlete's title for the activity, or the sport
 * @param sport     the sport for an imported activity, null for a gym session
 * @param distanceKm  distance where there is one
 * @param durationMin duration where there is one
 * @param setsDone    sets completed, gym only
 * @param setsTotal   sets planned, gym only
 * @param inProgress  a gym session started and never finished
 */
public record HistoryRow(
        Kind kind,
        UUID id,
        Instant when,
        String label,
        String sport,
        Double distanceKm,
        Integer durationMin,
        Integer setsDone,
        Integer setsTotal,
        boolean inProgress) {

    /** Where a row came from, which is the only thing the template branches on. */
    public enum Kind {
        /** Logged in the app against a schedule: {@code /sessions/{id}}. */
        GYM,
        /** Imported from a device or a connected account: {@code /activities/{id}}. */
        ACTIVITY
    }

    public boolean isGym() {
        return kind == Kind.GYM;
    }

    /** The link for this row, which differs by kind and is the reason {@link #kind} exists. */
    public String href() {
        return (isGym() ? "/sessions/" : "/activities/") + id;
    }
}
