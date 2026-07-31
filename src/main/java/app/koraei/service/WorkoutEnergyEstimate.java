package app.koraei.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Component;

/**
 * What a gym session cost, when nothing measured it.
 *
 * <p>A workout imported from a watch carries the watch's own calorie figure, and that is always
 * preferred: it was computed from a heart rate this application never saw. A workout performed in
 * the application has no such figure, and the choice is between showing nothing and showing an
 * estimate. This class is the estimate, and it exists as its own class so that the assumptions
 * behind it are written down in one place and can be argued with.
 *
 * <p>The formula is the standard MET equation from the Compendium of Physical Activities:
 *
 * <pre>kcal per minute = MET × 3.5 × body mass in kg / 200</pre>
 *
 * <p>The MET value is the debatable part. The Compendium lists resistance training at 3.5 for light
 * or moderate effort and 6.0 for vigorous effort, and this application cannot tell which one it is
 * watching. It uses the lower figure deliberately. The duration it is multiplied by is wall-clock
 * time from "Esegui" to "Termina", which includes every rest between sets and every minute spent
 * queueing for a rack — treating all of that as vigorous effort is how a fitness app ends up telling
 * someone they burned 800 calories doing eight sets of curls, and an over-estimate here becomes a
 * real eating decision on the nutrition page.
 *
 * <p>No weight on the profile means no estimate. There is no default body mass that is not somebody
 * else's.
 */
@Component
public class WorkoutEnergyEstimate {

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
     * @param durationSeconds wall-clock length of the session
     * @param bodyMassKg      the athlete's weight, or null when they have not entered one
     * @return the estimate in kilocalories, or null when it cannot honestly be made
     */
    public Integer estimateKcal(Integer durationSeconds, BigDecimal bodyMassKg) {
        if (durationSeconds == null || durationSeconds <= 0
                || bodyMassKg == null || bodyMassKg.signum() <= 0) {
            return null;
        }

        BigDecimal minutes = BigDecimal.valueOf(durationSeconds)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(MAX_CREDITED_MINUTES));

        BigDecimal kcal = MET_RESISTANCE_TRAINING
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
