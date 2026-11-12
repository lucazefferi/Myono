package app.myono.service;

import org.springframework.stereotype.Component;

/**
 * Computes training load using Banister's TRIMP (spec §9.4).
 *
 * <p>TRIMP turns "how hard was that session?" into a single number by weighting duration by
 * intensity, where intensity is how close the average heart rate sat to the athlete's maximum. The
 * weighting is exponential, so twenty minutes near threshold count for far more than twenty easy
 * minutes — which is what makes the numbers comparable across a hard interval session and a long
 * slow run.
 *
 * <p>This class is the single place the formula lives. The dashboard and the AI coach both read the
 * stored result, so they can never disagree about the same session (spec §4.3).
 *
 * <p>The value is computed once at import and persisted, because its inputs never change. If the
 * formula is ever revised, a batch job recomputes history rather than every query paying for it.
 */
@Component
public class TrainingLoadCalculator {

    /** Assumed resting heart rate when the athlete has not measured their own (spec §9.4). */
    public static final int DEFAULT_RESTING_HR = 60;

    /** Banister's coefficients for the exponential intensity weighting. */
    private static final double INTENSITY_FACTOR = 0.64;
    private static final double EXPONENT_FACTOR = 1.92;

    /**
     * @param durationSeconds session duration
     * @param avgHeartRate    average heart rate over the session, in bpm
     * @param maxHeartRate    the athlete's maximum heart rate, declared or estimated
     * @param restingHeartRate the athlete's resting heart rate, or {@code null} for the default
     * @return the TRIMP score, or {@code null} when the inputs cannot support a meaningful value —
     *     a session with no heart-rate data has no load we can honestly report, and inventing one
     *     would quietly corrupt every weekly total built on top of it
     */
    public Double calculate(
            Integer durationSeconds, Integer avgHeartRate, Integer maxHeartRate, Integer restingHeartRate) {

        if (durationSeconds == null || durationSeconds <= 0 || avgHeartRate == null || maxHeartRate == null) {
            return null;
        }

        int resting = restingHeartRate != null ? restingHeartRate : DEFAULT_RESTING_HR;
        if (maxHeartRate <= resting) {
            return null; // nonsensical profile data; better no number than a negative one
        }

        double heartRateReserve = (double) (avgHeartRate - resting) / (maxHeartRate - resting);
        if (heartRateReserve <= 0) {
            return 0.0; // average at or below resting: real, but no training stimulus
        }

        double minutes = durationSeconds / 60.0;
        return trimp(minutes, heartRateReserve);
    }

    /**
     * The same score for a session whose intensity was worked out rather than measured.
     *
     * <p>For workouts the athlete typed in. There is no heart rate behind them, so the caller
     * derives the fraction of effort another way — from the pace, see {@link ManualEffort} — and this
     * applies Banister's own weighting to it. Here rather than there because the formula has one
     * home: a manual session and an imported one land in the same acute and chronic totals, and two
     * expressions of one exponential would drift apart the first time either was corrected.
     *
     * <p>Clamped to the range a heart-rate reserve can occupy. A fraction above one is an estimate
     * that overshot, not somebody training beyond their maximum, and the exponential would turn that
     * overshoot into a very large number.
     *
     * @param durationSeconds how long the session lasted
     * @param intensityFraction how hard it was, 0 to 1, standing in for the heart-rate reserve
     * @return the estimated TRIMP, or null when there is nothing to compute it from
     */
    public Double estimateFromIntensity(Integer durationSeconds, Double intensityFraction) {
        if (durationSeconds == null || durationSeconds <= 0 || intensityFraction == null) {
            return null;
        }
        double fraction = Math.max(0, Math.min(1, intensityFraction));
        if (fraction == 0) {
            return 0.0;
        }
        return trimp(durationSeconds / 60.0, fraction);
    }

    /** Banister's weighting itself, in one place: minutes, weighted exponentially by intensity. */
    private static double trimp(double minutes, double intensity) {
        return minutes * intensity * INTENSITY_FACTOR * Math.exp(EXPONENT_FACTOR * intensity);
    }
}
