package app.koraei.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Component;

import app.koraei.model.SportType;

/**
 * What a workout cost, when nothing measured it.
 *
 * <p>A workout that carries a provider's own calorie figure is always preferred: it was computed
 * from a heart rate this application never saw. Two common cases have no such figure, and for both
 * the choice is between showing nothing and showing an estimate.
 *
 * <ul>
 *   <li>A workout performed in the application. There is no device involved at all.
 *   <li>A workout synced from Strava. Its bulk endpoint, {@code /athlete/activities}, returns
 *       summary objects, and a summary object has no {@code calories} field — only the per-activity
 *       detail endpoint does. So a backfill of thirty days of running stored thirty activities with
 *       no calorie figure whatsoever, and the athlete's "energy out today" tile showed the resting
 *       base and nothing else, every day, no matter how much they trained.
 * </ul>
 *
 * <p>The formula is the standard MET equation from the Compendium of Physical Activities:
 *
 * <pre>kcal per minute = MET × 3.5 × body mass in kg / 200</pre>
 *
 * <p>The MET value is the debatable part, and every one of them here is the Compendium's
 * <em>moderate</em> entry rather than its vigorous one. The application cannot tell how hard a
 * session was — that is what the heart rate it does not have would have told it — and the duration
 * being multiplied is wall-clock time, which for a gym session includes every rest between sets and
 * every minute spent queueing for a rack. Treating all of that as vigorous effort is how a fitness
 * app ends up telling someone they burned 800 calories doing eight sets of curls, and an
 * over-estimate here becomes a real eating decision on the nutrition page.
 *
 * <p>No weight on the profile means no estimate. There is no default body mass that is not somebody
 * else's.
 */
@Component
public class WorkoutEnergyEstimate {

    /**
     * Compendium of Physical Activities, moderate entry for each sport.
     *
     * <p>Running 8 km/h is 8.3 (code 12030), cycling 16-19 km/h is 6.8 (01040), swimming leisurely
     * is 6.0 (18310), walking briskly is 3.5 (17200), hiking is 6.0 (17080), resistance training is
     * 3.5 (02054). Anything unrecognised is priced as general conditioning, 4.0.
     *
     * <p>One table, not one number: pricing an hour's running as an hour's gym work was the other
     * half of the same wrong answer, and it under-counts by more than half.
     */
    private static BigDecimal metFor(SportType sport) {
        if (sport == null) {
            return new BigDecimal("4.0");
        }
        return switch (sport) {
            case RUNNING -> new BigDecimal("8.3");
            case CYCLING -> new BigDecimal("6.8");
            case SWIMMING -> new BigDecimal("6.0");
            case HIKING -> new BigDecimal("6.0");
            case WALKING -> new BigDecimal("3.5");
            case STRENGTH -> MET_RESISTANCE_TRAINING;
            case TRAINING, OTHER -> new BigDecimal("4.0");
        };
    }

    /** Compendium of Physical Activities, code 02054: resistance training, moderate effort. */
    private static final BigDecimal MET_RESISTANCE_TRAINING = new BigDecimal("3.5");

    /** The constant in the MET equation: 3.5 ml O2 per kg per minute, 200 kcal per litre. */
    private static final BigDecimal ML_OXYGEN_PER_KG_MINUTE = new BigDecimal("3.5");
    private static final BigDecimal KCAL_DIVISOR = new BigDecimal("200");

    /**
     * The longest stretch that counts towards the estimate, in minutes.
     *
     * <p>Three hours. Beyond that the likeliest explanation is a session left open on a phone in a
     * pocket, not a workout, and the elapsed time is then a measurement of forgetfulness. The
     * session still records its real duration — only the energy figure stops growing, because that
     * is the number that would otherwise leak into the nutrition page as permission to eat.
     */
    static final int MAX_CREDITED_MINUTES = 180;

    /**
     * A gym session, which is what the in-app tracker records.
     *
     * @param durationSeconds wall-clock length of the session
     * @param bodyMassKg      the athlete's weight, or null when they have not entered one
     * @return the estimate in kilocalories, or null when it cannot honestly be made
     */
    public Integer estimateKcal(Integer durationSeconds, BigDecimal bodyMassKg) {
        return estimateKcal(SportType.STRENGTH, durationSeconds, bodyMassKg);
    }

    /**
     * @param sport           what was done, which decides the MET; unrecognised is priced as
     *                        general conditioning
     * @param durationSeconds wall-clock length of the session
     * @param bodyMassKg      the athlete's weight, or null when they have not entered one
     * @return the estimate in kilocalories, or null when it cannot honestly be made
     */
    public Integer estimateKcal(SportType sport, Integer durationSeconds, BigDecimal bodyMassKg) {
        if (durationSeconds == null || durationSeconds <= 0
                || bodyMassKg == null || bodyMassKg.signum() <= 0) {
            return null;
        }

        BigDecimal minutes = BigDecimal.valueOf(durationSeconds)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(MAX_CREDITED_MINUTES));

        BigDecimal kcal = metFor(sport)
                .multiply(ML_OXYGEN_PER_KG_MINUTE)
                .multiply(bodyMassKg)
                .divide(KCAL_DIVISOR, 6, RoundingMode.HALF_UP)
                .multiply(minutes);

        // Rounded to the nearest whole calorie, and never rounded down to zero: a workout that
        // happened did not cost nothing, and a 0 in the history reads as a bug.
        int rounded = kcal.setScale(0, RoundingMode.HALF_UP).intValue();
        return Math.max(rounded, 1);
    }
}
