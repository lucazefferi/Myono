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
 * @param heartRateZones time spent in each intensity band; empty when the session has no heart-rate data
 */
public record ActivityDetail(
        UUID id,
        Instant startTime,
        String sportType,
        Integer durationSeconds,
        Integer movingTimeSeconds,
        Double distanceMeters,
        Double paceSecondsPerKm,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Integer avgPowerWatts,
        Integer maxPowerWatts,
        Integer avgCadence,
        Double elevationGainMeters,
        Integer calories,
        Double trainingLoad,
        List<HeartRateZone> heartRateZones,
        String source,
        String externalId) {

    /**
     * How long the second-by-second samples are kept: thirteen months, then TimescaleDB drops them
     * (V5). The same number the migration writes; {@code TheDetailIsKeptThirteenMonthsTest} keeps the
     * two in step.
     */
    public static final int TELEMETRY_KEPT_MONTHS = 13;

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

    /** «5:09», come ogni altro passo dell'applicazione ({@link Pace}); null senza distanza. */
    public String describePace() {
        return Pace.perKm(paceSecondsPerKm);
    }

    /** The workout's page on Strava, or {@code null} when it did not come from there. */
    public String stravaUrl() {
        return isFromStrava() ? "https://www.strava.com/activities/" + externalId : null;
    }
}
