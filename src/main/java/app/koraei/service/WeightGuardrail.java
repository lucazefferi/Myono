package app.koraei.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;

/**
 * Refuses a target weight that is dangerous, and explains why.
 *
 * <p>This is the one place in the application that says no to something the athlete typed about
 * their own body, so it is worth being clear about what it is and what it is not.
 *
 * <p><b>What it is.</b> A floor, at a BMI of 18.5 — the boundary the WHO calls underweight. An
 * athlete asking the app to help them reach a weight below that is asking it to assist with
 * something that harms them, and a tool whose whole job is to nudge daily behaviour towards a number
 * should not accept that number. The check needs only height, which the profile already has.
 *
 * <p><b>What it is not.</b> Not a diagnosis, not advice, and not a claim that any weight above the
 * floor is healthy for a given person. BMI is a population statistic and a poor description of an
 * individual — a lean, heavily muscled athlete can sit above 25 with no fat to lose, which is
 * exactly why there is no ceiling here. Refusing a target for being too high would be this class
 * pretending to know something it does not.
 *
 * <p><b>Blocking, not warning.</b> A warning that can be clicked past is a warning the product has
 * decided not to mean. If the floor is worth having, it is worth enforcing; if it is not, it should
 * not be here at all.
 *
 * <p>Without a height there is no floor to compute, and the target is accepted. Guessing a height in
 * order to refuse somebody is worse than accepting the number: the refusal would be arbitrary, and
 * the athlete would have no way to satisfy it.
 */
@Service
public class WeightGuardrail {

    /**
     * The BMI below which a target is refused.
     *
     * <p>18.5 is the WHO's underweight threshold. Not a number to tune: moving it down would make
     * this class complicit in something it exists to prevent, and moving it up would have it
     * refusing weights that are ordinary for a small-framed adult.
     */
    private static final BigDecimal MIN_SAFE_BMI = new BigDecimal("18.5");

    /** A target this far from the current weight is a typo, whichever direction it points. */
    private static final BigDecimal MAX_SENSIBLE_CHANGE_KG = new BigDecimal("60");

    /**
     * Whether this target may be stored.
     *
     * @param targetWeightKg what the athlete typed, or null when they cleared the field
     * @param heightCm       from the profile; null means no floor can be computed
     * @param currentWeightKg from the profile; null means the distance check is skipped
     * @return null when the target is acceptable, or a message key explaining the refusal
     */
    public String reject(BigDecimal targetWeightKg, BigDecimal heightCm, BigDecimal currentWeightKg) {
        if (targetWeightKg == null) {
            return null;
        }
        if (targetWeightKg.signum() <= 0) {
            return "goals.error.targetWeightInvalid";
        }
        BigDecimal floor = minimumSafeWeightKg(heightCm);
        if (floor != null && targetWeightKg.compareTo(floor) < 0) {
            return "goals.error.targetWeightUnsafe";
        }
        // A 40 kg swing is a plan; a 140 kg one is a decimal point in the wrong place. Checked after
        // the safety floor so the more serious refusal is the one the athlete is told about.
        if (currentWeightKg != null
                && currentWeightKg.subtract(targetWeightKg).abs().compareTo(MAX_SENSIBLE_CHANGE_KG) > 0) {
            return "goals.error.targetWeightFarFetched";
        }
        return null;
    }

    /**
     * The lowest weight this height can carry without falling under the underweight threshold.
     *
     * <p>Shown to the athlete alongside the refusal, because "that is too low" without a number is
     * an argument they cannot act on. Rounded up rather than down: rounding a floor down would
     * publish a figure a tenth of a kilogram below the line it is supposed to enforce.
     *
     * @return the floor in kilograms, or null when there is no height to compute it from
     */
    public BigDecimal minimumSafeWeightKg(BigDecimal heightCm) {
        if (heightCm == null || heightCm.signum() <= 0) {
            return null;
        }
        BigDecimal metres = heightCm.divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
        return MIN_SAFE_BMI.multiply(metres).multiply(metres).setScale(1, RoundingMode.CEILING);
    }
}
