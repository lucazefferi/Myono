package app.hybrx.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Everything the activity detail page shows above the charts (RF-08).
 *
 * <p>The telemetry itself is not in here: it is fetched separately by the browser from
 * {@code /api/activities/{id}/telemetry}, so the page renders immediately and the heavy series
 * arrive afterwards.
 *
 * @param title          the activity's own name - «Corsa facile», as the watch, Strava or the athlete
 *                       wrote it - or null; the page makes it its title (26/09, cut 5): the history
 *                       cuts a long name with an ellipsis, and a cut name is allowed only because the
 *                       page it opens says it whole
 * @param avgCadence     as stored: per leg for anything on foot ({@link Cadence}); the page prints
 *                       {@link #cadenceAsRead()}
 * @param heartRateZones time spent in each intensity band; empty when the session has no heart-rate data
 * @param durationSeconds the working time ({@code ActivityTime}): the athlete's effective time when
 *                       they wrote one, else the moving time, else the elapsed one
 * @param recordedSeconds the device's own working time, without the athlete's correction - where the
 *                       "tempo effettivo" field starts, and what an empty field goes back to
 * @param effective      whether {@code durationSeconds} is the athlete's own
 * @param personalBest   the classic distance this workout is the athlete's fastest at - {@code "5k"},
 *                       {@code "10k"}, {@code "half"}, {@code "marathon"} - or null; the page says it under
 *                       its title (26/09, after the checks of cut 5): the history had it only where it
 *                       fitted, which on a phone was never, and three places said the page showed it
 * @param maxHeartRate   the session's peak, or null. Shown since 10/10: it was stored and the page never said it -
 *                       Luca, with the workout read from a screenshot: «non ha caricato tutti i dati che gli ho dato»
 * @param calories       what the session cost, or null; shown since 10/10 for the same reason
 * @param caloriesMeasured whether a device measured them, or they are our estimate (written by hand, finished in the
 *                       application): the page says «stima» for the second
 * @param elevationGainMeters the climb, or null; shown since 10/10
 */
public record ActivityDetail(
        UUID id,
        Instant startTime,
        String sportType,
        String title,
        Integer durationSeconds,
        Double distanceMeters,
        Double paceSecondsPerKm,
        Integer avgHeartRate,
        Integer avgPowerWatts,
        Integer maxPowerWatts,
        Integer avgCadence,
        List<HeartRateZone> heartRateZones,
        String source,
        String externalId,
        Integer recordedSeconds,
        boolean effective,
        String personalBest,
        Integer maxHeartRate,
        Integer calories,
        boolean caloriesMeasured,
        Double elevationGainMeters) {

    /**
     * How long the second-by-second samples are kept: thirteen months, then TimescaleDB drops them
     * (V5). The same number the migration writes; {@code TheDetailIsKeptThirteenMonthsTest} keeps the
     * two in step.
     */
    public static final int TELEMETRY_KEPT_MONTHS = 13;

    /** Whether this workout is the athlete's fastest at a classic distance ({@link #personalBest}). */
    public boolean isPersonalBest() {
        return personalBest != null;
    }

    /** The working time as the page writes it, "28:59" or "1:05:12". */
    public String timeAsWritten() {
        return clock(durationSeconds);
    }

    /** The device's own time, the same way: what the effective-time field says it started from. */
    public String recordedAsWritten() {
        return clock(recordedSeconds);
    }

    /**
     * The three boxes of the effective-time field: the athlete's own time when there is one, empty
     * otherwise - the boxes then show their unit in grey, and saving them empty keeps the device's
     * time, which the hint under them spells out.
     */
    public Integer hoursPart() {
        return effective ? durationSeconds / 3600 : null;
    }

    public Integer minutesPart() {
        return effective ? durationSeconds % 3600 / 60 : null;
    }

    public Integer secondsPart() {
        return effective ? durationSeconds % 60 : null;
    }

    private static String clock(Integer seconds) {
        if (seconds == null) {
            return "";
        }
        int h = seconds / 3600;
        int m = seconds % 3600 / 60;
        int s = seconds % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }

    /**
     * The day the charts of this session stop being available, printed under them.
     *
     * <p>Asked for on 23/09: <i>«specifica che i valori telemetrici sono disponibili per 13 mesi»</i>.
     * With the uploaded file thrown away after the import, the samples in the database are the only
     * copy of the detail - so the page says until when, instead of letting the charts disappear one
     * day without a word. Approximate by a few days: the database drops samples a week-long chunk
     * at a time.
     */
    public Instant detailKeptUntil() {
        return startTime.atZone(java.time.ZoneOffset.UTC).plusMonths(TELEMETRY_KEPT_MONTHS).toInstant();
    }


    /**
     * Whether this workout came from Strava, and can therefore be linked back to it.
     *
     * <p>The link is not a convenience: the Strava API Agreement requires applications to give
     * users a clear way back to their Strava account, alongside the attribution their Brand
     * Guidelines specify. Answered here rather than in the template so no view has to know what the
     * source column happens to contain.
     */
    public boolean isFromStrava() {
        return "STRAVA".equals(source) && externalId != null;
    }

    /**
     * La cadenza come la legge chi fa questo sport: 176 passi al minuto per una corsa salvata come
     * 88, i giri della pedivella per una bici ({@link Cadence}); null senza cadenza.
     */
    public Integer cadenceAsRead() {
        return Cadence.asRead(sportType, avgCadence);
    }

    /** La chiave dell'unità accanto a {@link #cadenceAsRead()} e al grafico: «passi/min», «giri/min». */
    public String cadenceUnitKey() {
        return Cadence.unitFor(sportType).messageKey();
    }

    /** «5:09», come ogni altro passo dell'applicazione ({@link Pace}); null senza distanza. */
    public String describePace() {
        return Pace.perKm(paceSecondsPerKm);
    }

    /** The workout's page on Strava, or {@code null} when it did not come from there. */
    public String stravaUrl() {
        return isFromStrava() ? "https://www.strava.com/activities/" + externalId : null;
    }
}
