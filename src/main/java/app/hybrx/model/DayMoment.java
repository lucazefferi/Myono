package app.hybrx.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * I momenti della giornata in cui l'atleta può allenarsi, da uno a tutti (Luca, 29/10: «menu a tendina con selezione multipla
 * (da 1 a tutte le selezioni)»). Le ore sono quelle del mock approvato. Si salvano come maschera, un bit per momento
 * ({@code athlete_week_days.moments}, V180): l'ordine qui è l'ordine dei bit, e non si cambia.
 */
public enum DayMoment {

    MORNING(6, 10),
    LATE_MORNING(10, 13),
    EARLY_AFTERNOON(13, 16),
    AFTERNOON(16, 19),
    EVENING(19, 22);

    private final int from;
    private final int until;

    DayMoment(int from, int until) {
        this.from = from;
        this.until = until;
    }

    public int from() {
        return from;
    }

    public int until() {
        return until;
    }

    /** «6–10», per il nome sulla pagina e per il coach. */
    public String hours() {
        return from + "–" + until;
    }

    int bit() {
        return 1 << ordinal();
    }

    public static int maskOf(Set<DayMoment> moments) {
        return moments.stream().mapToInt(DayMoment::bit).sum();
    }

    public static Set<DayMoment> of(int mask) {
        EnumSet<DayMoment> moments = EnumSet.noneOf(DayMoment.class);
        for (DayMoment moment : values()) {
            if ((mask & moment.bit()) != 0) {
                moments.add(moment);
            }
        }
        return moments;
    }
}
