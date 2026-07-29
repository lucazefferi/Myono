package app.koraei.service;

import app.koraei.dto.AthleteProfile;
import app.koraei.model.Sex;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;

/**
 * Body mass index, and a body-fat estimate when the athlete has supplied what it needs.
 *
 * <p>BMI is arithmetic: weight over height squared, no judgement in it. It is reported without a
 * category on purpose — "overweight" for a bodybuilder at 95 kg and 12% fat is not information, it is
 * an insult with a number attached, and this application gives no health advice.
 *
 * <p>The body-fat estimate is the US Navy circumference method, which is the one that uses the
 * measurements an athlete can take alone with a tape:
 *
 * <ul>
 *   <li>men: {@code 495 / (1.0324 - 0.19077·log10(waist - neck) + 0.15456·log10(height)) - 450}
 *   <li>women: {@code 495 / (1.29579 - 0.35004·log10(waist + hip - neck) + 0.22100·log10(height)) - 450}
 * </ul>
 *
 * <p>Two honest limits, both stated in the interface next to the figure rather than buried here. It
 * carries an error of about three to four percentage points against a DEXA scan on an individual, so
 * it is useful as a trend and not as a verdict. And it needs every one of its inputs: no neck
 * measurement, no estimate — an earlier version of this file did not exist for exactly that reason,
 * because deriving a percentage from waist alone would have been inventing one.
 *
 * <p>Sex is required as well, since the two equations are different rather than differently
 * parameterised. Without it there is no figure, which is why the field is asked for.
 */
@Service
public class BodyComposition {

    /** Below this a BMI is a data-entry error rather than a person. */
    private static final double MIN_PLAUSIBLE_BMI = 8;

    /** The error margin of the circumference method, in percentage points, shown to the athlete. */
    public static final int BODY_FAT_ERROR_POINTS = 4;

    /**
     * Body mass index, or null when height or weight is missing.
     *
     * @return one decimal place, which is as much precision as the inputs deserve
     */
    public BigDecimal bmi(AthleteProfile profile) {
        if (profile == null || profile.weightKg() == null || profile.heightCm() == null) {
            return null;
        }
        double metres = profile.heightCm().doubleValue() / 100;
        if (metres <= 0) {
            return null;
        }
        double bmi = profile.weightKg().doubleValue() / (metres * metres);
        if (bmi < MIN_PLAUSIBLE_BMI) {
            return null;
        }
        return BigDecimal.valueOf(bmi).setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * The Navy body-fat estimate, or null when anything it needs is missing or implausible.
     *
     * <p>Returns null rather than throwing or clamping, because "we cannot say" is a real answer here
     * and the card is written to show nothing when that is the case. A waist smaller than the neck, or
     * a result outside 2–70%, means a tape was read wrong: no figure is better than a confident one.
     */
    public BigDecimal bodyFatPercent(AthleteProfile profile) {
        if (profile == null || profile.sex() == null || profile.heightCm() == null
                || profile.waistCm() == null || profile.neckCm() == null) {
            return null;
        }
        double height = profile.heightCm().doubleValue();
        double waist = profile.waistCm().doubleValue();
        double neck = profile.neckCm().doubleValue();

        double percent;
        if (profile.sex() == Sex.MALE) {
            double girth = waist - neck;
            if (girth <= 0) {
                return null;
            }
            percent = 495 / (1.0324 - 0.19077 * Math.log10(girth)
                    + 0.15456 * Math.log10(height)) - 450;
        } else {
            // The women's equation needs the hip as well; without it there is no estimate rather than
            // the men's formula applied to a body it was not fitted on.
            if (profile.hipCm() == null) {
                return null;
            }
            double girth = waist + profile.hipCm().doubleValue() - neck;
            if (girth <= 0) {
                return null;
            }
            percent = 495 / (1.29579 - 0.35004 * Math.log10(girth)
                    + 0.22100 * Math.log10(height)) - 450;
        }

        if (percent < 2 || percent > 70) {
            return null;
        }
        return BigDecimal.valueOf(percent).setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * What is still missing before a body-fat estimate is possible, as message key suffixes.
     *
     * <p>So the interface can say "add your neck measurement" instead of leaving a blank space. Empty
     * when the estimate is available.
     */
    public String missingForBodyFat(AthleteProfile profile) {
        if (profile == null) {
            return "sex";
        }
        if (profile.sex() == null) {
            return "sex";
        }
        if (profile.heightCm() == null) {
            return "height";
        }
        if (profile.waistCm() == null) {
            return "waist";
        }
        if (profile.neckCm() == null) {
            return "neck";
        }
        if (profile.sex() == Sex.FEMALE && profile.hipCm() == null) {
            return "hip";
        }
        return null;
    }
}
