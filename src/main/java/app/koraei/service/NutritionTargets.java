package app.koraei.service;

import app.koraei.dto.AthleteProfile;
import java.time.LocalDate;
import java.time.Period;
import org.springframework.stereotype.Service;

/**
 * The daily targets the nutrition card measures against, derived from the profile.
 *
 * <p>Derived, not stored, and that is the design rather than a shortcut. A stored target would be a
 * second copy of something computed from weight, height and age — data the athlete can change on
 * their profile at any moment — and the two would disagree the first time they corrected their
 * weight. Deriving also means the feature works the day it ships, with no form to fill in first.
 *
 * <p>Every number here is an estimate and the interface says so. Mifflin-St Jeor is the standard
 * resting-metabolism formula and is accurate to within about 10% for most people; the activity
 * factor is a single fixed multiplier rather than a questionnaire, because an athlete who trains is
 * not going to be characterised better by asking them to pick from five words. None of it is medical
 * advice, and none of it is worth more precision than the input deserves.
 *
 * <p>With no weight on the profile there are no targets at all. The card then shows what was eaten
 * without a ceiling, which is honest — a progress bar against a number invented from nothing would
 * not be.
 */
@Service
public class NutritionTargets {

    /**
     * Sedentary resting metabolism multiplied for someone who trains most days.
     *
     * <p>1.55 is the conventional "moderately active" factor. One number rather than a setting: the
     * error in the formula it multiplies is larger than the difference between the neighbouring
     * factors, so offering the choice would imply a precision that is not there.
     */
    private static final double ACTIVITY_FACTOR = 1.55;

    /** Grams of protein per kilogram, the usual range for someone training with weights. */
    private static final double PROTEIN_G_PER_KG = 1.8;

    /** Share of the day's energy from fat, at the lower end of the healthy range. */
    private static final double FAT_ENERGY_SHARE = 0.25;

    /** Millilitres of water per kilogram per day, before accounting for sweat. */
    private static final int WATER_ML_PER_KG = 35;

    private static final int KCAL_PER_G_PROTEIN = 4;
    private static final int KCAL_PER_G_CARB = 4;
    private static final int KCAL_PER_G_FAT = 9;

    /** Assumed when the profile has no date of birth: old enough to be a conservative estimate. */
    private static final int DEFAULT_AGE = 35;

    /** Assumed when the profile has no height, in centimetres. */
    private static final int DEFAULT_HEIGHT_CM = 175;

    /**
     * The day's targets, or {@link Targets#none()} when the profile cannot support an estimate.
     *
     * <p>Weight is the one field with no sensible default: it drives every number here, and guessing
     * it would produce four confident targets from nothing. Height and age are only refinements to
     * the energy figure, so a missing one falls back rather than voiding the estimate.
     */
    public Targets forProfile(AthleteProfile profile) {
        if (profile == null || profile.weightKg() == null || profile.weightKg().signum() <= 0) {
            return Targets.none();
        }
        double weight = profile.weightKg().doubleValue();
        double height = profile.heightCm() == null
                ? DEFAULT_HEIGHT_CM : profile.heightCm().doubleValue();
        int age = ageOf(profile.birthDate());

        // Mifflin-St Jeor, the sex-neutral midpoint: the profile does not ask for sex, and the
        // difference between the male and female constants (+5 / -161) is smaller than the formula's
        // own error. Splitting it is more honest than picking one and being wrong for half the users.
        double restingKcal = 10 * weight + 6.25 * height - 5 * age - 78;
        int kcal = (int) Math.round(restingKcal * ACTIVITY_FACTOR);

        int protein = (int) Math.round(weight * PROTEIN_G_PER_KG);
        int fat = (int) Math.round(kcal * FAT_ENERGY_SHARE / KCAL_PER_G_FAT);
        // Carbohydrate takes what energy is left, which is why it is computed last and floored at
        // zero: a very light athlete on a high protein target can mathematically leave nothing over,
        // and a negative carbohydrate target would be nonsense on a progress bar.
        int remaining = kcal - protein * KCAL_PER_G_PROTEIN - fat * KCAL_PER_G_FAT;
        int carbs = Math.max(0, remaining / KCAL_PER_G_CARB);
        int waterMl = (int) Math.round(weight * WATER_ML_PER_KG);

        return new Targets(kcal, carbs, protein, fat, waterMl);
    }

    private static int ageOf(LocalDate birthDate) {
        if (birthDate == null) {
            return DEFAULT_AGE;
        }
        int years = Period.between(birthDate, LocalDate.now()).getYears();
        return years > 0 && years < 120 ? years : DEFAULT_AGE;
    }

    /**
     * One day's targets, or nothing at all.
     *
     * <p>{@code none()} is a value rather than a null so the card has one thing to ask: "is there a
     * target for this?" A null would make four separate places responsible for remembering.
     */
    public record Targets(Integer kcal, Integer carbsG, Integer proteinG, Integer fatG,
            Integer waterMl) {

        public static Targets none() {
            return new Targets(null, null, null, null, null);
        }

        /** True when the profile supported an estimate, so the card can draw progress bars. */
        public boolean exist() {
            return kcal != null;
        }
    }
}
