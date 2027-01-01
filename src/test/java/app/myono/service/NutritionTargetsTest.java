package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.AthleteProfile;
import app.myono.dto.MacroTargetForm;
import app.myono.model.AthleteGoal;
import app.myono.model.SupportedLanguage;
import app.myono.model.Accent;
import app.myono.model.Theme;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Targets derived from the profile, and the case where there is nothing honest to derive.
 *
 * <p>The property worth pinning is not the exact number — every figure here is an estimate and the
 * interface says so — but that the four macros are consistent with the energy target. If protein,
 * fat and carbohydrate do not add up to roughly the kcal figure, a bar can be full while another is
 * empty and the card contradicts itself.
 */
class NutritionTargetsTest {

    private final NutritionTargets targets = new NutritionTargets();

    private static AthleteProfile profile(String weightKg, String heightCm, LocalDate birthDate) {
        return new AthleteProfile("Luca", "luca@example.com", birthDate,
                weightKg == null ? null : new BigDecimal(weightKg),
                heightCm == null ? null : new BigDecimal(heightCm),
                null, SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC, null, null, null, null, null, null, null, app.myono.model.LookStyle.BENTO, false);
    }

    @Test
    @DisplayName("no weight means no targets, rather than four numbers invented from nothing")
    void refusesToGuessWithoutWeight() {
        assertThat(targets.forProfile(profile(null, "178", LocalDate.of(1990, 1, 1)), List.of()))
                .isEqualTo(NutritionTargets.Targets.none());
        assertThat(targets.forProfile(profile("0", "178", null), List.of()))
                .isEqualTo(NutritionTargets.Targets.none());
        assertThat(targets.forProfile(null, List.of())).isEqualTo(NutritionTargets.Targets.none());
    }

    /** Height and age only refine the energy figure, so a missing one falls back rather than voids. */
    @Test
    @DisplayName("weight alone is enough")
    void weightAloneIsEnough() {
        var only = targets.forProfile(profile("78", null, null), List.of());

        assertThat(only.kcal()).isPositive();
        assertThat(only.proteinG()).isEqualTo(140);   // 78 kg at 1.8 g/kg
    }

    /**
     * The consistency that matters: the three macros have to account for the energy target, or a
     * full protein bar next to an empty carbohydrate bar would be arithmetic nobody can explain.
     */
    @Test
    @DisplayName("protein, fat and carbohydrate add up to the energy target")
    void macrosAccountForTheEnergyTarget() {
        var full = targets.forProfile(profile("78", "178", LocalDate.of(1990, 1, 1)), List.of());

        int fromMacros = full.proteinG() * 4 + full.fatG() * 9 + full.carbsG() * 4;
        // Within a few kcal: carbohydrate takes what is left after integer division.
        assertThat(fromMacros).isCloseTo(full.kcal(), org.assertj.core.data.Offset.offset(4));
    }

    @Test
    @DisplayName("the figures land in a range a person could actually eat")
    void staysInAPlausibleRange() {
        var full = targets.forProfile(profile("78", "178", LocalDate.of(1990, 1, 1)), List.of());

        assertThat(full.kcal()).isBetween(2000, 3200);
        assertThat(full.proteinG()).isBetween(100, 200);
        assertThat(full.fatG()).isBetween(50, 110);
        assertThat(full.carbsG()).isBetween(150, 450);
    }

    /**
     * A very light athlete on a high protein target can mathematically leave nothing over. A
     * negative carbohydrate target would be nonsense on a progress bar; since 25/09 it never goes below
     * 3 g/kg (Davide), so never below zero either.
     */
    @Test
    @DisplayName("carbohydrate never goes negative, however the numbers fall")
    void carbohydrateNeverGoesNegative() {
        var light = targets.forProfile(profile("35", "140", LocalDate.of(2010, 1, 1)), List.of());

        assertThat(light.carbsG()).isNotNegative();
    }

    // ---------- the athlete's own ceilings ----------
    //
    // Le regole di Davide (25/09, S-078): quello che l'atleta non tocca resta stimato e non va mai a
    // zero; se cambia solo le calorie le proteine restano stimate e il resto si divide fra
    // carboidrati e grassi come nella stima; carboidrati mai sotto 3 g/kg, grassi mai sotto 0,8 g/kg;
    // l'obiettivo di calorie segue i macronutrienti; oltre 100 kcal di differenza fra le calorie
    // scritte e quelle dei macro, un avviso.

    private static final AthleteProfile EIGHTY_KG = profile("80", "180", LocalDate.of(1990, 5, 1));

    private static int kcalOf(NutritionTargets.Targets targets) {
        return targets.proteinG() * 4 + targets.carbsG() * 4 + targets.fatG() * 9;
    }

    /**
     * Il difetto di S-078: con 2000 kcal scritte a mano le barre restavano quelle della stima e
     * sommavano 2744 kcal. La carta diceva due cose che non tornavano.
     */
    @Test
    @DisplayName("calories alone: protein stays estimated, carbohydrate and fat share the rest as the estimate does")
    void caloriesAloneSplitTheRestInTheEstimatesProportion() {
        var estimate = targets.forProfile(EIGHTY_KG, List.of());

        var result = targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm(2400, null, null, null));

        assertThat(result.kcal()).isEqualTo(2400);
        assertThat(result.proteinG()).isEqualTo(estimate.proteinG());
        assertThat(kcalOf(result)).isCloseTo(2400, org.assertj.core.data.Offset.offset(8));
        double estimateShare = estimate.carbsG() * 4.0 / (estimate.carbsG() * 4 + estimate.fatG() * 9);
        double share = result.carbsG() * 4.0 / (result.carbsG() * 4 + result.fatG() * 9);
        assertThat(share).isCloseTo(estimateShare, org.assertj.core.data.Offset.offset(0.01));
        assertThat(result.apart()).isFalse();
    }

    @Test
    @DisplayName("carbohydrate never below 3 g/kg and fat never below 0.8 g/kg, and then the card warns")
    void theFloorsHoldAndTheCardSaysTheSumIsApart() {
        var result = targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm(1500, null, null, null));

        assertThat(result.carbsG()).isGreaterThanOrEqualTo(240);
        assertThat(result.fatG()).isGreaterThanOrEqualTo(64);
        assertThat(result.kcal()).isEqualTo(1500);
        assertThat(result.apart()).isTrue();
    }

    @Test
    @DisplayName("what the athlete leaves alone never goes to zero, however little room they leave")
    void untouchedFiguresNeverGoToZero() {
        var result = targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm(800, 200, null, null));

        assertThat(result.carbsG()).isGreaterThanOrEqualTo(240);
        assertThat(result.fatG()).isGreaterThanOrEqualTo(64);
    }

    /** L'obiettivo di calorie segue i macronutrienti: più proteine sono più calorie, non meno carboidrati. */
    @Test
    @DisplayName("one macro typed replaces only itself, and the calorie target follows the macros")
    void oneMacroTypedAndTheCaloriesFollow() {
        var estimate = targets.forProfile(EIGHTY_KG, List.of());

        var result = targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm(null, 200, null, null));

        assertThat(result.proteinG()).isEqualTo(200);
        assertThat(result.carbsG()).isEqualTo(estimate.carbsG());
        assertThat(result.fatG()).isEqualTo(estimate.fatG());
        assertThat(result.kcal()).isEqualTo(kcalOf(result));
        assertThat(result.apart()).isFalse();
    }

    @Test
    @DisplayName("calories and macros both typed: kept as written, and a warning past 100 kcal apart")
    void bothTypedAreKeptAndWarnPastAHundred() {
        var apart = targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm(2000, 150, 400, 80));
        assertThat(apart.kcal()).isEqualTo(2000);
        assertThat(apart.carbsG()).isEqualTo(400);
        assertThat(apart.apart()).isTrue();

        // 150*4 + 400*4 + 80*9 = 2920
        assertThat(targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm(2900, 150, 400, 80)).apart())
                .isFalse();
        assertThat(targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm(2819, 150, 400, 80)).apart())
                .isTrue();
    }

    /**
     * Le soglie valgono anche sulla stima: Davide, 25/09, «le formule devono essere standard per
     * tutti». Un atleta di 150 kg a dieta scendeva a circa 0,7 g/kg di carboidrati; con le soglie la
     * stima sale, e le calorie seguono i macro.
     */
    @Test
    @DisplayName("the estimate keeps the floors too, for everybody, and its calories follow the macros")
    void theEstimateKeepsTheFloors() {
        var heavy = targets.forProfile(profile("150", "160", LocalDate.of(1956, 1, 1)),
                List.of(AthleteGoal.WEIGHT_LOSS));

        assertThat(heavy.carbsG()).isGreaterThanOrEqualTo(450);
        assertThat(heavy.fatG()).isGreaterThanOrEqualTo(120);
        assertThat(kcalOf(heavy)).isCloseTo(heavy.kcal(), org.assertj.core.data.Offset.offset(4));
        assertThat(heavy.apart()).isFalse();
    }

    /**
     * Clearing a box has to mean "work it out for me" and not "set it to nothing" - that is the
     * state an athlete lands in the first time they change their mind.
     */
    @Test
    @DisplayName("an empty override changes nothing")
    void emptyOverrideKeepsEveryDerivedFigure() {
        var derived = targets.forProfile(EIGHTY_KG, List.of());

        assertThat(targets.forAthlete(EIGHTY_KG, List.of(), new MacroTargetForm())).isEqualTo(derived);
        assertThat(targets.forAthlete(EIGHTY_KG, List.of(), null)).isEqualTo(derived);
    }

    /**
     * With no weight there is no estimate, but an athlete who types their own energy target still
     * gets a bar for it - better than telling them to fill in a profile field to see a number they
     * already know.
     */
    @Test
    @DisplayName("an override stands on its own when there is no estimate to override")
    void overrideWorksWithoutAProfile() {
        var noWeight = profile(null, "180", LocalDate.of(1990, 5, 1));

        var result = targets.forAthlete(noWeight, List.of(), new MacroTargetForm(2500, null, null, null));

        assertThat(result.kcal()).isEqualTo(2500);
        assertThat(result.proteinG()).isNull();
        assertThat(result.apart()).isFalse();
        // Tre macro scritti e nessuna caloria: le calorie seguono anche qui.
        assertThat(targets.forAthlete(noWeight, List.of(), new MacroTargetForm(null, 100, 200, 50)).kcal())
                .isEqualTo(1650);
    }

    /**
     * The bounds are sanity, not advice: they exist to catch a typed extra zero, which is why 200 g
     * of protein passes and 2000 g does not.
     */
    @Test
    @DisplayName("plausible ceilings are accepted and a typed extra zero is not")
    void rejectsOnlyTheImplausible() {
        assertThat(NutritionTargets.reject(new MacroTargetForm(3000, 200, 450, 90))).isNull();
        assertThat(NutritionTargets.reject(new MacroTargetForm())).isNull();

        assertThat(NutritionTargets.reject(new MacroTargetForm(null, 2000, null, null)))
                .isEqualTo("nutrition.targets.error.range");
        assertThat(NutritionTargets.reject(new MacroTargetForm(80_000, null, null, null)))
                .isEqualTo("nutrition.targets.error.range");
        // Below the floor as well as above the ceiling: 100 kcal a day is a typo, not a diet.
        assertThat(NutritionTargets.reject(new MacroTargetForm(100, null, null, null)))
                .isEqualTo("nutrition.targets.error.range");
    }

    /**
     * The estimate has to know what the athlete is training for.
     *
     * <p>It did not, and handed maintenance to everybody. An athlete who had ticked "lose weight"
     * was shown 2,773 kcal — precisely the figure that keeps them where they are — and said, quite
     * correctly, that it made no sense. The goal is on the goals page; there is no excuse for the
     * nutrition card not to have read it.
     */
    @Test
    @DisplayName("the weight-loss goal takes the energy target below maintenance, and lifts protein")
    void aCutIsACut() {
        AthleteProfile athlete = profile("78", "178", LocalDate.of(1995, 4, 12));

        var maintenance = targets.forProfile(athlete, List.of());
        var cutting = targets.forProfile(athlete, List.of(AthleteGoal.WEIGHT_LOSS));

        assertThat(cutting.kcal()).isLessThan(maintenance.kcal());
        // 15%, which is roughly half a kilo a week: a deficit is a rate, and the sustainable one is
        // small enough to keep the sessions this application exists to support.
        // Fifteen per cent - unless the floors lift it (Davide, 25/09, the same for everybody): at
        // 78 kg the cut leaves 230 g of carbohydrate, under 3 g/kg, and the calories follow the
        // macros, 2186 becoming 2203.
        assertThat(cutting.kcal()).isGreaterThanOrEqualTo(Math.round(maintenance.kcal() * 0.85f))
                .isLessThan(Math.round(maintenance.kcal() * 0.90f));
        assertThat(cutting.carbsG()).isGreaterThanOrEqualTo(234);
        // And more protein, not less. Eating under maintenance is exactly when the body takes the
        // difference out of muscle unless there is enough protein for it not to.
        assertThat(cutting.proteinG()).isGreaterThan(maintenance.proteinG());
    }

    @Test
    @DisplayName("the weight-gain goal goes the other way, by less")
    void aSurplusIsSmaller() {
        AthleteProfile athlete = profile("78", "178", LocalDate.of(1995, 4, 12));

        var maintenance = targets.forProfile(athlete, List.of());
        var building = targets.forProfile(athlete, List.of(AthleteGoal.WEIGHT_GAIN));

        assertThat(building.kcal()).isGreaterThan(maintenance.kcal());
        assertThat(building.proteinG()).isEqualTo(maintenance.proteinG());
    }

    /**
     * Goals are ticked on a page with a dozen of them and people change their minds. Both directions
     * at once is not an error to reject; it is a person who has not decided, and the honest reading
     * of "lose weight and gain weight" is maintenance.
     */
    @Test
    @DisplayName("both directions at once means maintenance rather than a contradiction")
    void contradictoryGoalsMeanMaintenance() {
        AthleteProfile athlete = profile("78", "178", LocalDate.of(1995, 4, 12));

        assertThat(targets.forProfile(athlete,
                        List.of(AthleteGoal.WEIGHT_LOSS, AthleteGoal.WEIGHT_GAIN)).kcal())
                .isEqualTo(targets.forProfile(athlete, List.of()).kcal());
    }

    /**
     * A deficit is a percentage of maintenance, and maintenance falls with the activity factor. For
     * a sedentary athlete the arithmetic can land under resting metabolism, which is not a target
     * this application should print on a progress bar whatever the goal says.
     */
    @Test
    @DisplayName("a cut never goes below resting metabolism")
    void neverBelowResting() {
        AthleteProfile athlete = profile("55", "160", LocalDate.of(1960, 1, 1));

        var cutting = targets.forProfile(athlete, List.of(AthleteGoal.WEIGHT_LOSS));

        // Rounded the same way forProfile rounds its own total, so the two figures are comparable.
        assertThat(cutting.kcal())
                .isGreaterThanOrEqualTo((int) Math.round(targets.restingKcal(athlete)));
    }

    /**
     * Senza peso la stima non ha numeri, e un obiettivo scritto a metà resta com'è (13/11, SpotBugs
     * BX_UNBOXING_IMMEDIATELY_REBOXED): le calorie della stima, nulle, passavano per un {@code int}, e chi aveva
     * scritto solo le proteine riceveva un NullPointerException invece dei suoi numeri.
     */
    @Test
    @DisplayName("without a weight, a protein target alone stays alone: no calories invented, no error")
    void aHalfTargetWithoutAWeightKeepsWhatWasTyped() {
        var result = targets.forAthlete(profile(null, "178", LocalDate.of(1990, 1, 1)), List.of(),
                new MacroTargetForm(null, 150, null, null));

        assertThat(result).isEqualTo(new NutritionTargets.Targets(null, null, 150, null));
    }

    /**
     * The sheet of the targets splits the calories as they are typed (macro-goals.js) with the rule written here: the same
     * cases are read by {@code mobile/tests/macro-goals.test.mjs}, and two rules apart would show one figure and save another.
     */
    @Test
    @DisplayName("il foglio degli obiettivi fa gli stessi conti mentre si scrive: i casi sono gli stessi delle prove del suo script")
    void theSheetSplitsAsTheServerDoes() throws Exception {
        var file = new tools.jackson.databind.ObjectMapper()
                .readTree(java.nio.file.Path.of("mobile/tests/fixtures/macro-goals.json").toFile());
        // No birth date: an estimate that reads the age would change on a birthday, and the file would not.
        var ageless = profile("80", "180", null);
        var estimate = targets.forProfile(ageless, List.of());
        var floors = NutritionTargets.Floors.of(ageless);
        assertThat(file.get("estimate")).as("la stima e i minimi di chi pesa ottanta chili").hasToString(String.format(
                "{\"kcal\":%d,\"protein\":%d,\"carbs\":%d,\"fat\":%d,\"floorCarbs\":%d,\"floorFat\":%d}", estimate.kcal(),
                estimate.proteinG(), estimate.carbsG(), estimate.fatG(), floors.carbsG(), floors.fatG()));
        assertThat(file.get("cases")).hasSizeGreaterThan(8).allSatisfy(one -> {
            var own = one.get("own");
            var now = targets.forAthlete(ageless, List.of(), new MacroTargetForm(typed(own, 0), typed(own, 1), typed(own, 2),
                    typed(own, 3)));
            assertThat(one.get("now")).as("scritti %s", own)
                    .hasToString("[" + now.kcal() + "," + now.proteinG() + "," + now.carbsG() + "," + now.fatG() + "]");
        });
    }

    private static Integer typed(tools.jackson.databind.JsonNode own, int at) {
        return own.get(at).isNull() ? null : own.get(at).intValue();
    }
}
