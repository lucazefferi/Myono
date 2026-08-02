package app.koraei.service;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.MacroTargetForm;
import app.koraei.model.AthleteGoal;
import app.koraei.model.Sex;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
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

    /**
     * Grams per kilogram while losing weight, which is higher rather than lower.
     *
     * <p>Eating below maintenance is the situation in which the body will take the difference out of
     * muscle unless there is enough protein not to. Cutting the energy target and leaving protein
     * where it was is the common way to lose the wrong tissue.
     */
    private static final double PROTEIN_G_PER_KG_CUTTING = 2.0;

    /**
     * What the energy target becomes when the athlete has chosen to lose weight.
     *
     * <p>The estimate used to be maintenance for everybody, whatever they had said they were
     * training for. An athlete who had ticked "lose weight" was handed 2,773 kcal — the number they
     * need to stay exactly as they are — and reported, correctly, that it made no sense.
     *
     * <p>Fifteen per cent, because a deficit is a rate and the sustainable one is small. It works
     * out at roughly half a kilo a week, which is the range most guidance settles on for keeping
     * training quality while losing fat. A quarter off would show faster on the scale and cost the
     * sessions this application exists to support.
     */
    private static final double DEFICIT_FOR_WEIGHT_LOSS = 0.85;

    /** And a surplus for the athlete building: small, for the same reason the deficit is small. */
    private static final double SURPLUS_FOR_WEIGHT_GAIN = 1.10;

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
        return forProfile(profile, List.of());
    }

    /**
     * The same, adjusted for what the athlete has said they are training for.
     *
     * <p>Maintenance is the right answer only for an athlete whose goal is to stay the same size.
     * Handing it to somebody who has ticked "lose weight" is handing them the number that guarantees
     * they will not — and that was the estimate for every athlete, whatever they had chosen, until
     * this overload existed.
     *
     * <p>Selecting both directions at once is not an error to reject: goals are ticked on a page
     * with a dozen of them and people change their minds. It means maintenance, which is the honest
     * reading of "I want to lose weight and gain weight".
     *
     * @param goals the goals from the goals page; empty means no adjustment
     */
    public Targets forProfile(AthleteProfile profile, List<AthleteGoal> goals) {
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
        double maintenance = restingKcal * profile.activityFactor();

        // And then the goal, which is the whole point of having asked for one. Never below resting
        // metabolism, whatever the arithmetic says: a target under what the body spends lying still
        // is not a diet this application should print on a progress bar.
        boolean cutting = goals != null && goals.contains(AthleteGoal.WEIGHT_LOSS)
                && !goals.contains(AthleteGoal.WEIGHT_GAIN);
        boolean building = goals != null && goals.contains(AthleteGoal.WEIGHT_GAIN)
                && !goals.contains(AthleteGoal.WEIGHT_LOSS);

        double adjusted = maintenance;
        if (cutting) {
            adjusted = Math.max(restingKcal, maintenance * DEFICIT_FOR_WEIGHT_LOSS);
        } else if (building) {
            adjusted = maintenance * SURPLUS_FOR_WEIGHT_GAIN;
        }
        int kcal = (int) Math.round(adjusted);

        int protein = (int) Math.round(
                weight * (cutting ? PROTEIN_G_PER_KG_CUTTING : PROTEIN_G_PER_KG));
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
