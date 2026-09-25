package app.hybrx.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.hybrx.dto.ActivityLap;
import app.hybrx.dto.ActivityLaps;

/**
 * I lap di un allenamento come li legge il coach: nella chat, con i suoi strumenti, e nella carta
 * dell'ultima seduta della home. Una classe e non un metodo privato in ognuna delle due, perché un
 * blocco scritto dentro a un coach raggiunge quel coach e basta.
 *
 * <p>Luca, 25/09, dopo i lap sulla pagina e dal telefono: <i>«E il coach deve leggerli»</i>. Una corsa
 * di ripetute letta solo dal passo medio è una corsa lenta; letta a lap è quattro chilometri veloci con
 * il recupero in mezzo.
 *
 * <p><b>I conti li fa Java</b>, come per il passo della seduta: il tempo, i chilometri e il passo di
 * ogni lap, e quale è stato il più veloce e il più lento. Il più veloce e il più lento si scelgono fra
 * i lap <em>interi</em> - almeno un quinto del più lungo - perché il moncone da dieci metri in fondo a
 * una corsa va a 2:30 al chilometro, e un coach che lo chiama «il lap più veloce» ha letto male. Per lo
 * stesso motivo un moncone non ha un passo da citare.
 *
 * <p><b>Un tetto</b>: i primi {@value #MOST_LISTED} lap, e quanti ne restano fuori. Un'ultra in lap
 * automatici sono cinquanta righe, e il coach paga ogni token; il più veloce e il più lento li
 * contano tutti. Un lap solo è l'allenamento intero, e non dice niente che il riepilogo non dica già.
 */
public final class LapsForTheCoach {

    /** Quanti lap si scrivono al più: i primi. */
    static final int MOST_LISTED = 30;

    /** Un lap è intero se è lungo almeno questa parte del più lungo: il moncone finale no. */
    static final double FULL_LAP_SHARE = 0.2;

    private static final String NEVER_DIVIDE = "Times, distances and paces are given: quote them,"
            + " NEVER divide a time by a distance.";

    private LapsForTheCoach() {
    }

    /** Righe per un prompt, sotto alla seduta; vuote con meno di due lap. */
    public static String promptLines(ActivityLaps laps) {
        if (laps == null || laps.laps().size() < 2) {
            return "";
        }
        List<ActivityLap> all = laps.laps();
        double longest = longest(all);
        StringBuilder text = new StringBuilder();
        text.append("- Laps, as the watch marked them (").append(all.size()).append(" laps). ")
                .append(NEVER_DIVIDE).append('\n');
        for (ActivityLap lap : all.subList(0, Math.min(MOST_LISTED, all.size()))) {
            text.append("  ").append(lap.index()).append(": ").append(laps.time(lap));
            if (lap.distanceMeters() != null) {
                text.append(", ").append(laps.km(lap, Locale.ROOT)).append(" km");
            }
            if (isFull(lap, longest)) {
                text.append(", ").append(ActivityLap.pace(lap.paceSecondsPerKm())).append(" /km");
            } else if (lap.distanceMeters() != null) {
                text.append(" (a short stretch: no pace to quote)");
            }
            text.append('\n');
        }
        if (all.size() > MOST_LISTED) {
            text.append("  (").append(all.size() - MOST_LISTED).append(" more laps not listed)\n");
        }
        Extremes extremes = extremes(all, longest);
        if (extremes != null) {
            text.append("  Fastest full lap: ").append(extremes.fastest().index()).append(" (")
                    .append(ActivityLap.pace(extremes.fastest().paceSecondsPerKm())).append(" /km);")
                    .append(" slowest full lap: ").append(extremes.slowest().index()).append(" (")
                    .append(ActivityLap.pace(extremes.slowest().paceSecondsPerKm())).append(" /km).")
                    .append(" A lap shorter than a fifth of the longest one is left out of these two.\n");
        }
        return text.toString();
    }

    /** La stessa lettura, in campi, per uno strumento della chat; vuota con meno di due lap. */
    public static Map<String, Object> toolShape(ActivityLaps laps) {
        if (laps == null || laps.laps().size() < 2) {
            return Map.of();
        }
        List<ActivityLap> all = laps.laps();
        double longest = longest(all);
        Map<String, Object> shape = new LinkedHashMap<>();
        shape.put("count", all.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ActivityLap lap : all.subList(0, Math.min(MOST_LISTED, all.size()))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("lap", lap.index());
            row.put("time", laps.time(lap));
            if (lap.distanceMeters() != null) {
                row.put("km", laps.km(lap, Locale.ROOT));
            }
            if (isFull(lap, longest)) {
                row.put("pacePerKm", ActivityLap.pace(lap.paceSecondsPerKm()));
            }
            rows.add(row);
        }
        shape.put("laps", rows);
        if (all.size() > MOST_LISTED) {
            shape.put("notListed", all.size() - MOST_LISTED);
        }
        Extremes extremes = extremes(all, longest);
        if (extremes != null) {
            shape.put("fastestFullLap", extremes.fastest().index());
            shape.put("fastestPacePerKm", ActivityLap.pace(extremes.fastest().paceSecondsPerKm()));
            shape.put("slowestFullLap", extremes.slowest().index());
            shape.put("slowestPacePerKm", ActivityLap.pace(extremes.slowest().paceSecondsPerKm()));
        }
        shape.put("note", NEVER_DIVIDE);
        return shape;
    }

    private record Extremes(ActivityLap fastest, ActivityLap slowest) {
    }

    /** Il più veloce e il più lento fra i lap interi; null se ce n'è meno di due. */
    private static Extremes extremes(List<ActivityLap> all, double longest) {
        ActivityLap fastest = null;
        ActivityLap slowest = null;
        int full = 0;
        for (ActivityLap lap : all) {
            if (!isFull(lap, longest)) {
                continue;
            }
            full++;
            if (fastest == null || lap.paceSecondsPerKm() < fastest.paceSecondsPerKm()) {
                fastest = lap;
            }
            if (slowest == null || lap.paceSecondsPerKm() > slowest.paceSecondsPerKm()) {
                slowest = lap;
            }
        }
        return full < 2 ? null : new Extremes(fastest, slowest);
    }

    private static double longest(List<ActivityLap> all) {
        return all.stream().map(ActivityLap::distanceMeters).filter(d -> d != null)
                .mapToDouble(Double::doubleValue).max().orElse(0);
    }

    /** Con una distanza, un passo, e lungo almeno un quinto del più lungo. */
    private static boolean isFull(ActivityLap lap, double longest) {
        return lap.paceSecondsPerKm() != null && longest > 0
                && lap.distanceMeters() >= longest * FULL_LAP_SHARE;
    }
}
