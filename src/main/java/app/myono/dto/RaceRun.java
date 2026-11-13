package app.myono.dto;

import java.util.List;

import app.myono.service.Durations;

/**
 * Le corse che una gara può essere, e quella collegata: per il foglio del risultato (04/10, «la gara e
 * la corsa dello stesso giorno: bisogna che siano collegate»).
 *
 * @param candidates le attività del giorno della gara, dalla più vecchia: quelle fra cui l'atleta sceglie
 * @param linked quella collegata - scelta dall'atleta, o trovata dalla regola automatica - o null
 * @param lifts per un test di forza, le alzate lette dalla seduta della sua scheda finita quel giorno (06/11, Davide: il
 *     risultato «dalla serie da 5»), o null
 */
public record RaceRun(List<ActivitySummary> candidates, ActivitySummary linked, ResultView.Test lifts) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public RaceRun {
        candidates = candidates == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(candidates));
    }

    public RaceRun(List<ActivitySummary> candidates, ActivitySummary linked) {
        this(candidates, linked, null);
    }

    /**
     * Il risultato come l'orologio l'ha registrato, per riempire il foglio quando l'atleta non l'ha
     * ancora scritto: il tempo, i chilometri, la frequenza media e il dislivello della corsa collegata.
     * Quello che l'atleta scrive vince; questo è quello che il foglio gli propone. Null senza una corsa.
     */
    public ResultView prefill() {
        return fromTheWatch(linked);
    }

    /** Il risultato che una corsa dice di sé, o null senza la corsa. */
    public static ResultView fromTheWatch(ActivitySummary run) {
        if (run == null) {
            return null;
        }
        java.math.BigDecimal km = run.distanceMeters() == null || run.distanceMeters() <= 0 ? null
                : java.math.BigDecimal.valueOf(run.distanceMeters())
                        .divide(java.math.BigDecimal.valueOf(1000), 2, java.math.RoundingMode.HALF_UP)
                        .stripTrailingZeros();
        java.math.BigDecimal climb = run.elevationGainMeters() == null || run.elevationGainMeters() < 1 ? null
                : java.math.BigDecimal.valueOf(Math.round(run.elevationGainMeters()));
        Short heartRate = run.avgHeartRate() == null || run.avgHeartRate() <= 0 ? null
                : run.avgHeartRate().shortValue();
        return new ResultView(Durations.asWritten(run.durationSeconds()), km, heartRate, climb, null);
    }
}
