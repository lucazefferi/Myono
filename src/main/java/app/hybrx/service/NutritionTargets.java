package app.hybrx.service;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.MacroTargetForm;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.Lifestyle;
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
 * one at a time, and {@link #forAthlete} is where that happens. The estimate is a starting
 * point, not a verdict: somebody eating 2 g/kg of protein wants 180 g on the bar rather than the
 * 150 g this formula computes, and they know something about themselves that a formula does not. The
 * derived numbers stay derived for every field they leave alone, so correcting their weight still
 * moves everything they have not pinned. How the four hold together once one of them is typed is
 * Davide's rule of 25/09, written on {@link #forAthlete}.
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

    /** Davide, 25/09: the carbohydrate an athlete's own calorie target never pushes below, per kg. */
    static final double MIN_CARBS_G_PER_KG = 3.0;

    /** And the fat, for the same reason. */
    static final double MIN_FAT_G_PER_KG = 0.8;

    /**
     * How far typed calories and the calories of the macros may be apart before the card says so.
     *
     * <p>Davide, 25/09: ±100 kcal a day. Below that it is rounding and grams typed in round numbers.
     */
    static final int KCAL_APART = 100;

    static final int KCAL_PER_G_PROTEIN = 4;
    static final int KCAL_PER_G_CARB = 4;
    static final int KCAL_PER_G_FAT = 9;

    /**
     * The day's targets, adjusted for what the athlete has said they are training for, or
     * {@link Targets#none()} when the profile cannot support an estimate.
     *
     * <p>Weight is the one field with no sensible default: it drives every number here, and guessing
     * it would produce four confident targets from nothing. Height and age are only refinements to
     * the energy figure, so a missing one falls back rather than voiding the estimate.
     *
     * <p>Maintenance is the right answer only for an athlete whose goal is to stay the same size.
     * Handing it to somebody who has ticked "lose weight" is handing them the number that guarantees
     * they will not — and that was the estimate for every athlete, whatever they had chosen, until
     * the goals were read here.
     *
     * <p>Selecting both directions at once is not an error to reject: goals are ticked on a page
     * with a dozen of them and people change their minds. It means maintenance, which is the honest
     * reading of "I want to lose weight and gain weight".
     *
     * @param goals the goals from the goals page; empty means no adjustment
     */
    public Targets forProfile(AthleteProfile profile, List<AthleteGoal> goals) {
        return forProfile(profile, goals, false);
    }

    /**
     * The same, saying whether the phone measured today's movement.
     *
     * <p>Measured, the target starts from the base without movement ({@link Lifestyle#SEDENTARY}, 1.2): the food monitor
     * then takes off the day's active calories the phone counted, and the profile's factor - which is an estimate of the
     * same movement - would count it twice (Luca and Davide, 20/10, «la strada B»). Estimated, the profile's factor, and
     * the monitor takes off only the workouts.
     *
     * @param dayMeasured whether the phone sent today's active calories ({@code DailyEnergy.wholeDay()})
     */
    public Targets forProfile(AthleteProfile profile, List<AthleteGoal> goals, boolean dayMeasured) {
        if (profile == null || profile.weightKg() == null || profile.weightKg().signum() <= 0) {
            return Targets.none();
        }
        double weight = profile.weightKg().doubleValue();

        double restingKcal = restingKcal(profile);
        // Their own activity factor rather than one constant for everybody: sedentary to six
        // sessions a week is 1.2 to 1.725, which on a 1700 kcal resting rate is nearly 900 kcal.
        // With the phone's day the movement is measured and taken off by the monitor: the base alone.
        double maintenance = restingKcal
                * (dayMeasured ? Lifestyle.SEDENTARY.activityFactor() : profile.activityFactor());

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
        // Carbohydrate takes what energy is left, which is why it is computed last.
        int remaining = kcal - protein * KCAL_PER_G_PROTEIN - fat * KCAL_PER_G_FAT;
        int carbs = remaining / KCAL_PER_G_CARB;

        // The floors hold here too, the same for everybody: Davide, 25/09, «le formule devono essere
        // standard per tutti». Carbohydrate used to be floored at zero only, and a heavy athlete
        // cutting was left with 0.7 g/kg. When a floor lifts a macro, the calories follow the macros
        // - which for somebody of 150 kg on a cut takes the estimate from about 2200 to over 4000.
        int carbFloor = (int) Math.ceil(MIN_CARBS_G_PER_KG * weight);
        int fatFloor = (int) Math.ceil(MIN_FAT_G_PER_KG * weight);
        if (carbs < carbFloor || fat < fatFloor) {
            carbs = Math.max(carbs, carbFloor);
            fat = Math.max(fat, fatFloor);
            kcal = protein * KCAL_PER_G_PROTEIN + carbs * KCAL_PER_G_CARB + fat * KCAL_PER_G_FAT;
        }

        return new Targets(kcal, carbs, protein, fat);
    }

    /**
     * The targets the card measures against: the estimate, with the athlete's own figures in it.
     *
     * <p>Le regole sono di Davide (25/09, scan S-078). Prima ogni campo scritto sostituiva solo sé
     * stesso: con 2000 kcal scritte a mano le tre barre restavano quelle della stima e sommavano
     * 2744 kcal, e la carta diceva due cose che non tornavano. Adesso:
     * <ul>
     *   <li>quello che l'atleta non tocca resta stimato;</li>
     *   <li>se scrive le calorie, le proteine restano stimate (dipendono dal peso) e quello che
     *       avanza va a carboidrati e grassi nella proporzione della stima - o tutto a quello dei due
     *       che non ha scritto;</li>
     *   <li>nella ripartizione, come nella stima, i carboidrati non scendono sotto {@value #MIN_CARBS_G_PER_KG} g/kg
     *       e i grassi sotto {@value #MIN_FAT_G_PER_KG} g/kg, così un obiettivo basso non porta
     *       mai a zero una barra;</li>
     *   <li>senza calorie scritte l'obiettivo di calorie segue i macronutrienti: più proteine sono
     *       più calorie, non meno carboidrati;</li>
     *   <li>con le calorie scritte restano quelle, anche quando i macro non ci stanno dentro: è il
     *       caso di {@link Targets#apart()}, e la carta lo dice. Il cibo si misura sulle calorie,
     *       perché da loro dipende tutto il resto.</li>
     * </ul>
     *
     * <p>Le soglie valgono anche sulla stima ({@link #forProfile}), uguali per tutti: Davide, 25/09.
     *
     * @param own the athlete's own figures, any of them null; null or empty means the estimate
     */
    public Targets forAthlete(AthleteProfile profile, List<AthleteGoal> goals, MacroTargetForm own) {
        return forAthlete(profile, goals, own, false);
    }

    /**
     * The same, saying whether the phone measured today's movement ({@link #forProfile(AthleteProfile, List, boolean)}).
     * The athlete's own figures still win: a target they wrote is theirs, phone or not.
     */
    public Targets forAthlete(AthleteProfile profile, List<AthleteGoal> goals, MacroTargetForm own,
            boolean dayMeasured) {
        Targets estimate = forProfile(profile, goals, dayMeasured);
        if (own == null || !own.hasAny()) {
            return estimate;
        }
        Integer protein = own.getProteinG() != null ? own.getProteinG() : estimate.proteinG();
        Integer carbs = own.getCarbsG();
        Integer fat = own.getFatG();
        boolean splitsTheCalories = own.getKcal() != null && estimate.kcal() != null
                && (carbs == null || fat == null);
        if (splitsTheCalories) {
            int left = own.getKcal() - protein * KCAL_PER_G_PROTEIN
                    - (carbs == null ? 0 : carbs * KCAL_PER_G_CARB)
                    - (fat == null ? 0 : fat * KCAL_PER_G_FAT);
            double carbShare = carbs != null ? 0 : fat != null ? 1 : shareOfCarbs(estimate);
            double weight = profile.weightKg().doubleValue();
            if (carbs == null) {
                carbs = Math.max((int) Math.ceil(MIN_CARBS_G_PER_KG * weight),
                        (int) Math.round(left * carbShare / KCAL_PER_G_CARB));
            }
            if (fat == null) {
                fat = Math.max((int) Math.ceil(MIN_FAT_G_PER_KG * weight),
                        (int) Math.round(left * (1 - carbShare) / KCAL_PER_G_FAT));
            }
        } else {
            carbs = carbs != null ? carbs : estimate.carbsG();
            fat = fat != null ? fat : estimate.fatG();
        }
        Integer kcal = own.getKcal();
        if (kcal == null) {
            kcal = protein != null && carbs != null && fat != null
                    ? protein * KCAL_PER_G_PROTEIN + carbs * KCAL_PER_G_CARB + fat * KCAL_PER_G_FAT
                    : estimate.kcal();
        }
        return new Targets(kcal, carbs, protein, fat);
    }

    /** Carbohydrate's part of the energy carbohydrate and fat share in the estimate. */
    private static double shareOfCarbs(Targets estimate) {
        double carbKcal = estimate.carbsG() * (double) KCAL_PER_G_CARB;
        double both = carbKcal + estimate.fatG() * (double) KCAL_PER_G_FAT;
        return both <= 0 ? 0.5 : carbKcal / both;
    }

    /**
     * What the athlete spends existing, before any training: resting metabolism, Mifflin-St Jeor.
     *
     * <p>With the athlete's own constant when they have told us: +5 for men, -161 for women, and the
     * midpoint of the two when they have not. That gap is 166 kcal a day — more than the meal
     * somebody would skip to hit a target — which is why the question is asked rather than averaged
     * away. Height and age fall back to a stand-in for the same reason a missing weight does not: a
     * target is worth computing from three figures out of four.
     *
     * <p>One method rather than the formula written twice, and now one class: it moved to
     * {@link RestingMetabolism} when the workout estimate needed the same figure — a MET is a
     * multiple of resting metabolism, so pricing an hour of training against the athlete's own
     * resting rate is what makes their age, height and sex count. Two copies of Mifflin-St Jeor,
     * one under the nutrition target and one under the calories of a session, would be two
     * expressions that happen to agree until one of them is corrected.
     *
     * @return kcal a day at rest; the caller has already established the profile has a weight
     */
    double restingKcal(AthleteProfile profile) {
        return RestingMetabolism.kcalPerDay(profile);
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
                || outside(form.getFatG(), 0, MAX_FAT_G)) {
            return "nutrition.targets.error.range";
        }
        return null;
    }

    /** Null passes: an empty field is the athlete handing that number back to the estimate. */
    private static boolean outside(Integer value, int min, int max) {
        return value != null && (value < min || value > max);
    }

    /**
     * One day's targets, or nothing at all.
     *
     * <p>{@code none()} is a value rather than a null so the card has one thing to ask: "is there a
     * target for this?" A null would make four separate places responsible for remembering.
     */
    public record Targets(Integer kcal, Integer carbsG, Integer proteinG, Integer fatG) {

        public static Targets none() {
            return new Targets(null, null, null, null);
        }

        /**
         * True when the calorie target and the calories of the three macros are more than
         * {@value NutritionTargets#KCAL_APART} kcal apart - which happens only when the athlete typed
         * the calories, since otherwise the calories follow the macros.
         *
         * <p>The card shows a warning then: a total of 2000 over bars worth 2744 was S-078, and
         * without a word it reads as a fault of the application rather than two numbers of theirs.
         */
        public boolean apart() {
            if (kcal == null || carbsG == null || proteinG == null || fatG == null) {
                return false;
            }
            int ofTheMacros = proteinG * KCAL_PER_G_PROTEIN + carbsG * KCAL_PER_G_CARB + fatG * KCAL_PER_G_FAT;
            return Math.abs(kcal - ofTheMacros) > KCAL_APART;
        }
    }
}
