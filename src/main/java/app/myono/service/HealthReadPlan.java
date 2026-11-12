package app.myono.service;

import app.myono.dto.HealthReadWindow;
import app.myono.dto.HealthWorkoutWindow;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** A seven-day foreground read has bounded cost and needs no historical/background permission. */
public final class HealthReadPlan {
    private HealthReadPlan() {}

    public static List<HealthReadWindow> windows(ZoneId zone, Instant now) {
        var today = now.atZone(zone).toLocalDate();
        var windows = new ArrayList<HealthReadWindow>();
        for (int offset = 6; offset >= 0; offset--) {
            var date = today.minusDays(offset);
            var start = date.atStartOfDay(zone).toInstant();
            var end = date.plusDays(1).atStartOfDay(zone).toInstant();
            if (end.isAfter(now)) end = now;
            if (end.isAfter(start)) windows.add(new HealthReadWindow(date, start, end));
        }
        return List.copyOf(windows);
    }

    /**
     * Le sette notti, attribuite al mattino che le chiude.
     *
     * <p>Non le stesse finestre dei passi, e non per pignoleria: una notte normale attraversa la
     * mezzanotte, quindi sommarla dentro al giorno solare la spezzerebbe in due - tre ore ieri e
     * quattro oggi, su ogni singola notte. La finestra va dalle 18:00 della sera prima alle 12:00
     * del giorno, che copre sia chi va a letto presto sia chi si alza tardi, e il giorno con cui e'
     * etichettata e' quello del risveglio: e' cosi' che una dormita viene raccontata.
     *
     * <p>Diciotto ore stanno sotto il tetto di ventisei che il lettore nativo accetta per una
     * finestra, quindi il ponte le legge con lo stesso codice dei passi.
     */
    public static List<HealthReadWindow> sleepWindows(ZoneId zone, Instant now) {
        var today = now.atZone(zone).toLocalDate();
        var windows = new ArrayList<HealthReadWindow>();
        for (int offset = 6; offset >= 0; offset--) {
            var date = today.minusDays(offset);
            var start = date.minusDays(1).atTime(18, 0).atZone(zone).toInstant();
            var end = date.atTime(12, 0).atZone(zone).toInstant();
            if (end.isAfter(now)) end = now;
            if (end.isAfter(start)) windows.add(new HealthReadWindow(date, start, end));
        }
        return List.copyOf(windows);
    }

    /** The workouts of the last thirty days, read in the foreground only: never a background access. */
    public static HealthWorkoutWindow workoutWindow(Instant now) {
        return new HealthWorkoutWindow(now.minus(Duration.ofDays(30)), now);
    }
}
