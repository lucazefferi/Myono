package app.hybrx.dto;



import app.hybrx.model.Activity;
import app.hybrx.service.ActivityService;

import java.time.Instant;

/**
 * Everything needed to create an activity, passed across a module boundary.
 *
 * <p>The importer builds one of these and hands it to {@link ActivityService}; it never touches the
 * {@link Activity} entity or its repository directly (spec §4.4). Keeping the boundary at a plain
 * record is what would let the importer become a separate service one day without renegotiating
 * anything.
 *
 * <p>Note the absence of a user id field — the caller passes it separately, so it can only come
 * from the server-side security context and never from a decoded file.
 *
 * @param externalId      dedup key; the file's SHA-256 for manual uploads
 * @param source          where the activity came from, e.g. {@code FIT_UPLOAD}
 * @param trainingLoad    TRIMP score, or {@code null} when heart-rate data was missing
 */
public record NewActivity(
        Instant startTime,
        String sportType,
        Integer durationSeconds,
        Integer movingTimeSeconds,
        Double distanceMeters,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Double avgPaceSecondsPerKm,
        Integer avgPowerWatts,
        Integer maxPowerWatts,
        Integer avgCadence,
        Double elevationGainMeters,
        Integer calories,
        Double trainingLoad,
        String externalId,
        String source) {

    /** Più dislivello di così in un'attività sola non è una misura, è una lettura sbagliata. */
    public static final double MOST_ELEVATION_M = 20_000;

    /**
     * Una sola porta per le cinque sorgenti (file, telefono, a mano, nell'app, rilettura; Strava fino al 19/10).
     *
     * <p>S-065: un passo calcolato da una distanza per caso, o un dislivello oltre la colonna,
     * facevano «numeric field overflow» sull'inserimento, e dal telefono arrivano a lotti: un
     * allenamento così e nessuno dei suoi vicini si salvava, a ogni sincronizzazione. Qui diventano
     * vuoti, che è quello che sono.
     */
    public NewActivity {
        avgPaceSecondsPerKm = Pace.storable(avgPaceSecondsPerKm);
        if (elevationGainMeters != null
                && (elevationGainMeters.isNaN() || elevationGainMeters < 0
                        || elevationGainMeters > MOST_ELEVATION_M)) {
            elevationGainMeters = null;
        }
    }

    /**
     * A workout already on file, in the shape the importers hand over: its identity and its figures.
     *
     * <p>Two readers: the observation a legacy row receives before another one joins it
     * ({@code ActivitySourceRepository.ensurePrimary}), and a second app on the same phone, which
     * brings only what this does not have ({@code DuplicateWorkoutMerge}).
     */
    public static NewActivity of(Activity activity) {
        return new NewActivity(activity.getStartTime(), activity.getSportType(),
                activity.getDurationSeconds(), activity.getMovingTimeSeconds(),
                number(activity.getDistanceMeters()), integer(activity.getAvgHr()),
                integer(activity.getMaxHr()), number(activity.getAvgPaceSecondsPerKm()),
                integer(activity.getAvgPowerWatts()), integer(activity.getMaxPowerWatts()),
                integer(activity.getAvgCadence()), number(activity.getElevationGainMeters()),
                activity.getCalories(), number(activity.getTrainingLoad()), activity.getExternalId(),
                activity.getSource());
    }

    /**
     * What {@code later} measured that this does not have: its values where this has none, and
     * nothing where this already has one. The identity - start, sport, id, source - is this one's.
     *
     * <p>A second sending of the same workout fills gaps and rewrites nothing (see
     * {@code ActivityService.fillGaps}).
     */
    public NewActivity gapsFilledBy(NewActivity later) {
        return new NewActivity(startTime, sportType,
                gap(durationSeconds, later.durationSeconds),
                gap(movingTimeSeconds, later.movingTimeSeconds),
                gap(distanceMeters, later.distanceMeters),
                gap(avgHeartRate, later.avgHeartRate),
                gap(maxHeartRate, later.maxHeartRate),
                gap(avgPaceSecondsPerKm, later.avgPaceSecondsPerKm),
                gap(avgPowerWatts, later.avgPowerWatts),
                gap(maxPowerWatts, later.maxPowerWatts),
                gap(avgCadence, later.avgCadence),
                gap(elevationGainMeters, later.elevationGainMeters),
                gap(calories, later.calories),
                gap(trainingLoad, later.trainingLoad),
                externalId, source);
    }

    /** Whether any measurement is here at all: a {@link #gapsFilledBy} that found none is empty. */
    public boolean measuresAnything() {
        return java.util.stream.Stream.of(durationSeconds, movingTimeSeconds, distanceMeters,
                        avgHeartRate, maxHeartRate, avgPaceSecondsPerKm, avgPowerWatts, maxPowerWatts,
                        avgCadence, elevationGainMeters, calories, trainingLoad)
                .anyMatch(java.util.Objects::nonNull);
    }

    /** This, with the gaps filled from {@code gaps}; what this already has stays. */
    public NewActivity with(NewActivity gaps) {
        return new NewActivity(startTime, sportType,
                known(durationSeconds, gaps.durationSeconds),
                known(movingTimeSeconds, gaps.movingTimeSeconds),
                known(distanceMeters, gaps.distanceMeters),
                known(avgHeartRate, gaps.avgHeartRate),
                known(maxHeartRate, gaps.maxHeartRate),
                known(avgPaceSecondsPerKm, gaps.avgPaceSecondsPerKm),
                known(avgPowerWatts, gaps.avgPowerWatts),
                known(maxPowerWatts, gaps.maxPowerWatts),
                known(avgCadence, gaps.avgCadence),
                known(elevationGainMeters, gaps.elevationGainMeters),
                known(calories, gaps.calories),
                known(trainingLoad, gaps.trainingLoad),
                externalId, source);
    }

    private static Double number(java.math.BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private static Integer integer(Short value) {
        return value == null ? null : value.intValue();
    }

    private static <T> T gap(T mine, T theirs) {
        return mine == null ? theirs : null;
    }

    private static <T> T known(T mine, T theirs) {
        return mine != null ? mine : theirs;
    }
}
