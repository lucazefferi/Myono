package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One row of «Attività recenti» (16/12, Luca: «elenco delle ultime 5 attività [...] paginato a 5»): a workout or a race,
 * drawn small with the command that opens it whole. The rows come from the days of {@code LastSessionsService}, newest
 * first, races first on their day.
 *
 * @param session   the workout, or null for a race
 * @param race      the race or test, or null for a workout
 * @param newestDay true on the newest day of the card: only there the upload of a screen or a .FIT is offered
 * @param first     true on the newest workout, the one «Valuta questo allenamento» is about
 */
public record RecentActivity(LastSessionCard session, FinishedRace race, boolean newestDay, boolean first) {

    public boolean isRace() {
        return race != null;
    }

    /** The rows of the days, in pages of {@code size}. */
    public static List<List<RecentActivity>> pagesOf(List<TrainingDay> days, int size) {
        List<RecentActivity> rows = new ArrayList<>();
        boolean assessed = false;
        for (int at = 0; at < days.size(); at++) {
            TrainingDay day = days.get(at);
            for (FinishedRace race : day.races()) {
                rows.add(new RecentActivity(null, race, at == 0, false));
            }
            for (LastSessionCard session : day.sessions()) {
                rows.add(new RecentActivity(session, null, at == 0, !assessed));
                assessed = true;
            }
        }
        List<List<RecentActivity>> pages = new ArrayList<>();
        for (int from = 0; from < rows.size(); from += size) {
            pages.add(Collections.unmodifiableList(new ArrayList<>(rows.subList(from, Math.min(rows.size(), from + size)))));
        }
        return Collections.unmodifiableList(pages);
    }
}
