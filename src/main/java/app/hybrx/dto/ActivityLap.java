package app.hybrx.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Un lap di un allenamento, come lo segna l'orologio: a mano, o da solo ogni chilometro.
 *
 * <p>Chiesto il 25/09, con la tabella dei lap di Garmin accanto: <i>«Hybrx non mostra i lap nei
 * dettagli attività, aggiungere»</i>. Arrivano dal {@code .FIT} (i messaggi {@code lap}), da Strava
 * (i {@code laps} del dettaglio dell'attività, che l'import scarica già) e dal telefono, Health
 * Connect e HealthKit ({@code HealthWorkoutService}, dal 25/09), e si salvano in
 * {@code activity_laps} con la loro fonte.
 *
 * @param index          da 1, nell'ordine in cui l'orologio li ha scritti
 * @param elapsedSeconds il tempo del lap, pause comprese, con i decimi quando la fonte li ha (il
 *                       {@code .FIT}: «5:17.7»; Strava li dà interi)
 * @param distanceMeters la distanza del lap, o null quando la fonte non la dà
 */
public record ActivityLap(int index, double elapsedSeconds, Double distanceMeters) {

    /** Più di così non è un allenamento: un maratoneta in lap automatici ne fa 43. */
    public static final int MOST_LAPS = 500;

    /**
     * I lap che si tengono: con un tempo, al più {@link #MOST_LAPS}, rinumerati da 1. Una distanza
     * negativa o impossibile diventa assente, il lap resta: il tempo è comunque suo.
     */
    public static List<ActivityLap> keep(List<ActivityLap> laps) {
        List<ActivityLap> kept = new ArrayList<>();
        for (ActivityLap lap : laps) {
            if (kept.size() == MOST_LAPS) {
                break;
            }
            if (lap == null || !(lap.elapsedSeconds() > 0) || lap.elapsedSeconds() > 86_400) {
                continue;
            }
            Double distance = lap.distanceMeters() == null || !(lap.distanceMeters() >= 0)
                    || lap.distanceMeters() > 1_000_000 ? null : lap.distanceMeters();
            kept.add(new ActivityLap(kept.size() + 1, lap.elapsedSeconds(), distance));
        }
        return kept;
    }

    /** Il passo medio del lap, tempo diviso distanza come lo calcola Garmin; null senza distanza. */
    public Double paceSecondsPerKm() {
        return distanceMeters == null || distanceMeters <= 0 ? null
                : elapsedSeconds / (distanceMeters / 1000.0);
    }

    /**
     * Un tempo come lo scrive l'orologio: «5:17.7», «1:02:03.4», senza decimi quando non servono.
     */
    public static String time(double seconds, boolean tenths) {
        long total = Math.round(seconds * 10);
        if (!tenths) {
            total = Math.round(seconds) * 10;
        }
        long whole = total / 10;
        long h = whole / 3600;
        long m = whole % 3600 / 60;
        long s = whole % 60;
        String clock = h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
        return tenths ? clock + "." + total % 10 : clock;
    }

    /** Chilometri con due decimali, nella lingua della pagina: «1,00». */
    public static String km(Double meters, Locale locale) {
        return meters == null ? "—" : String.format(locale, "%.2f", meters / 1000.0);
    }

    /** Un passo in minuti e secondi al chilometro, arrotondato al secondo: «5:18». */
    public static String pace(Double secondsPerKm) {
        if (secondsPerKm == null) {
            return "—";
        }
        long whole = Math.round(secondsPerKm);
        return whole / 60 + ":" + String.format("%02d", whole % 60);
    }
}
