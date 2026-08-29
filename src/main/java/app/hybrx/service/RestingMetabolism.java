package app.hybrx.service;

import java.time.LocalDate;
import java.time.Period;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.model.Sex;

/**
 * What a body costs to keep running, before anything is done with it: Mifflin-St Jeor.
 *
 * <p>Its own class because two very different figures are built on it and neither may hold its own
 * copy. The nutrition page uses it as the floor a day's target is raised from. The workout estimate
 * uses it as the unit a MET is a multiple <em>of</em> — which is what lets a manually entered
 * session's calories depend on age, height and sex rather than on weight alone.
 *
 * <p>That second use is worth stating, because the usual MET equation hides it. {@code kcal/min =
 * MET × 3.5 × kg / 200} treats 3.5 ml O₂ per kg per minute as everybody's resting rate — a
 * population average standing in for a person. A MET is by definition a multiple of resting
 * metabolism, so multiplying the athlete's own resting rate is the same equation with the average
 * taken out of it: a 60-year-old woman of 55 kg and a 25-year-old man of 90 kg stop being charged
 * the same rate per kilo for the same hour.
 *
 * <p>Defaults where a figure is missing, and only where the alternative is no answer at all. Height
 * and age fall back; weight does not, because it is the term the whole formula turns on and a
 * default weight is somebody else's body.
 */
public final class RestingMetabolism {

    /** Minutes in a day, for turning a daily figure into a per-minute one. */
    private static final double MINUTES_PER_DAY = 1440;

    /** Stand-ins used only when the profile has not been filled in; see the class note. */
    private static final int DEFAULT_HEIGHT_CM = 175;
    private static final int DEFAULT_AGE = 35;

    private RestingMetabolism() {
    }

    /**
     * Resting energy expenditure in kcal a day, or null without a weight.
     *
     * @param profile the athlete; a null weight means no honest answer, and null is that answer
     */
    public static Double kcalPerDay(AthleteProfile profile) {
        if (profile == null || profile.weightKg() == null) {
            return null;
        }
        double weight = profile.weightKg().doubleValue();
        double height = profile.heightCm() == null
                ? DEFAULT_HEIGHT_CM : profile.heightCm().doubleValue();
        return 10 * weight + 6.25 * height - 5 * ageOf(profile.birthDate()) + sexConstant(profile);
    }

    /** The same figure by the minute, which is the unit a MET multiplies. */
    public static Double kcalPerMinute(AthleteProfile profile) {
        Double daily = kcalPerDay(profile);
        return daily == null ? null : daily / MINUTES_PER_DAY;
    }

    /**
     * The Mifflin-St Jeor constant: +5 for a man, −161 for a woman.
     *
     * <p>The midpoint when sex is unstated, which is what this application used for everybody before
     * the question existed. The gap is 166 kcal a day — more than the meal somebody would skip to
     * hit a target — which is why it is asked rather than averaged away.
     */
    private static double sexConstant(AthleteProfile profile) {
        if (profile.sex() == null) {
            return -78;
        }
        return profile.sex() == Sex.MALE ? 5 : -161;
    }

    static int ageOf(LocalDate birthDate) {
        if (birthDate == null) {
            return DEFAULT_AGE;
        }
        int years = Period.between(birthDate, LocalDate.now()).getYears();
        return years > 0 && years < 120 ? years : DEFAULT_AGE;
    }
}
