package app.koraei.service;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.MacroTargetForm;
import app.koraei.model.Sex;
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
 * resting-metabolism formula and is accurate to within about 10% for most people. The activity factor
 * used to be one constant for everybody, justified by that error bar; it is the athlete's declared
 * lifestyle now, because sedentary to six sessions a week is 1.2 to 1.725 and no error bar covers
 * nearly 900 kcal a day. None of it is medical advice, and none of it is worth more precision than
 * the input deserves.
 *
 * <p>With no weight on the profile there are no targets at all. The card then shows what was eaten
 * without a ceiling, which is honest — a progress bar against a number invented from nothing would
 * not be.
 *
 * <p><b>The athlete has the last word.</b> Each of the four figures can be replaced with their own,
 * one at a time, and {@link Targets#overriddenBy} is where that happens. The estimate is a starting
 * point, not a verdict: somebody eating 2 g/kg of protein wants 180 g on the bar rather than the
 * 150 g this formula computes, and they know something about themselves that a formula does not. The
 * derived numbers stay derived for every field they leave alone, so correcting their weight still
 * moves everything they have not pinned.
 */
@Service
public class NutritionTargets {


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

        // Mifflin-St Jeor, with the athlete's own constant when they have told us: +5 for men, -161
        // for women, and the midpoint of the two when they have not. That gap is 166 kcal a day -
        // more than the meal somebody would skip to hit a target - which is why the question is asked
        // rather than averaged away.
        double restingKcal = 10 * weight + 6.25 * height - 5 * age + sexConstant(profile);
        // And their own activity factor rather than one constant for everybody: sedentary to six
        // sessions a week is 1.2 to 1.725, which on a 1700 kcal resting rate is nearly 900 kcal.
        int kcal = (int) Math.round(restingKcal * profile.activityFactor());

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

    /**
     * What the athlete spends existing, before any training: resting metabolism, rounded.
     *
     * <p>Deliberately the resting figure and not the {@link #forProfile} energy target, which already
     * has the activity factor folded in. The fourth tile on the dashboard shows expenditure as
     * "base + training", and it can only do that honestly if the base excludes the training —
     * otherwise the day's workout would be counted twice, once inside the multiplier and once beside
     * it.
     *
     * @return kcal a day at rest, or null when the profile has no weight to compute it from
     */
    public Integer restingKcal(AthleteProfile profile) {
        if (profile == null || profile.weightKg() == null || profile.weightKg().signum() <= 0) {
            return null;
        }
        double weight = profile.weightKg().doubleValue();
        double height = profile.heightCm() == null
                ? DEFAULT_HEIGHT_CM : profile.heightCm().doubleValue();
        return (int) Math.round(10 * weight + 6.25 * height - 5 * ageOf(profile.birthDate())
                + sexConstant(profile));
    }

    /**
     * The widest values the athlete may type, matching the CHECK constraints in V15.
     *
     * <p>Sanity, not advice. This application offers no dietary guidance and says so on the page, so
     * these bounds exist for one purpose: catching a typed extra zero. 8000 kcal is a Tour de France
     * stage and 500 g of protein is not a diet anyone follows — both are still cheaper to allow than
     * to argue about, and the athlete is the one who knows what they are doing.
     */
    private static final int MAX_KCAL = 8000;
    private static final int MIN_KCAL = 800;
    private static final int MAX_PROTEIN_G = 500;
    private static final int MAX_CARBS_G = 1500;
    private static final int MAX_FAT_G = 400;
    private static final int MAX_WATER_ML = 10_000;

    /**
     * Checks a set of athlete-set ceilings before anything is stored.
     *
     * <p>Static because it is a statement about the numbers themselves and is needed by
     * {@code UserService} while it saves them; keeping it here means the form, the service and the
     * V15 constraints cannot drift into three different opinions about what is acceptable.
     *
     * @return null when every value is acceptable, or the message key to show
     */
    public static String reject(MacroTargetForm form) {
        if (outside(form.getKcal(), MIN_KCAL, MAX_KCAL)
                || outside(form.getProteinG(), 0, MAX_PROTEIN_G)
                || outside(form.getCarbsG(), 0, MAX_CARBS_G)
                || outside(form.getFatG(), 0, MAX_FAT_G)
                || outside(form.getWaterMl(), 0, MAX_WATER_ML)) {
            return "nutrition.targets.error.range";
        }
        return null;
    }

    /** Null passes: an empty field is the athlete handing that number back to the estimate. */
    private static boolean outside(Integer value, int min, int max) {
        return value != null && (value < min || value > max);
    }

    /**
     * The Mifflin-St Jeor constant for this athlete: +5 for men, -161 for women.
     *
     * <p>The midpoint when sex is unstated, which is what this application used for everybody before
     * the question existed. The gap is 166 kcal a day - more than the meal somebody would skip to hit
     * a target - which is why it is asked rather than averaged away.
     */
    private static double sexConstant(AthleteProfile profile) {
        if (profile.sex() == null) {
            return -78;
        }
        return profile.sex() == Sex.MALE ? 5 : -161;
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

        /**
         * These targets with the athlete's own figures in place of the derived ones.
         *
         * <p>Field by field, so overriding protein alone leaves the rest derived. It also works when
         * there was no estimate at all: an athlete with no weight on their profile who types their
         * own energy target gets a bar for it, and null bars for everything they did not type —
         * which is better than telling them to fill in a profile field to see a number they already
         * know.
         */
        public Targets overriddenBy(MacroTargetForm own) {
            if (own == null || !own.hasAny()) {
                return this;
            }
            return new Targets(
                    own.getKcal() != null ? own.getKcal() : kcal,
                    own.getCarbsG() != null ? own.getCarbsG() : carbsG,
                    own.getProteinG() != null ? own.getProteinG() : proteinG,
                    own.getFatG() != null ? own.getFatG() : fatG,
                    own.getWaterMl() != null ? own.getWaterMl() : waterMl);
        }
    }
}
