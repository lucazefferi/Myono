package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.MacroTargetForm;
import app.koraei.model.AthleteGoal;
import app.koraei.model.SupportedLanguage;
import app.koraei.model.Accent;
import app.koraei.model.Background;
import app.koraei.model.Theme;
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
                null, SupportedLanguage.ITALIAN, Theme.DARK, Accent.PINK, Background.FULL, null, null, null, null, null, null, false);
    }

    @Test
    @DisplayName("no weight means no targets, rather than four numbers invented from nothing")
    void refusesToGuessWithoutWeight() {
        assertThat(targets.forProfile(profile(null, "178", LocalDate.of(1990, 1, 1))).exist()).isFalse();
        assertThat(targets.forProfile(profile("0", "178", null)).exist()).isFalse();
        assertThat(targets.forProfile(null).exist()).isFalse();
    }

    /** Height and age only refine the energy figure, so a missing one falls back rather than voids. */
    @Test
    @DisplayName("weight alone is enough")
    void weightAloneIsEnough() {
        var only = targets.forProfile(profile("78", null, null));

        assertThat(only.exist()).isTrue();
        assertThat(only.kcal()).isPositive();
        assertThat(only.proteinG()).isEqualTo(140);   // 78 kg at 1.8 g/kg
        assertThat(only.waterMl()).isEqualTo(2730);   // 78 kg at 35 ml/kg
    }

    /**
     * The consistency that matters: the three macros have to account for the energy target, or a
     * full protein bar next to an empty carbohydrate bar would be arithmetic nobody can explain.
     */
    @Test
    @DisplayName("protein, fat and carbohydrate add up to the energy target")
    void macrosAccountForTheEnergyTarget() {
        var full = targets.forProfile(profile("78", "178", LocalDate.of(1990, 1, 1)));

        int fromMacros = full.proteinG() * 4 + full.fatG() * 9 + full.carbsG() * 4;
        // Within a few kcal: carbohydrate takes what is left after integer division.
        assertThat(fromMacros).isCloseTo(full.kcal(), org.assertj.core.data.Offset.offset(4));
    }

    @Test
    @DisplayName("the figures land in a range a person could actually eat")
    void staysInAPlausibleRange() {
        var full = targets.forProfile(profile("78", "178", LocalDate.of(1990, 1, 1)));

        assertThat(full.kcal()).isBetween(2000, 3200);
        assertThat(full.proteinG()).isBetween(100, 200);
        assertThat(full.fatG()).isBetween(50, 110);
        assertThat(full.carbsG()).isBetween(150, 450);
    }

    /**
     * A very light athlete on a high protein target can mathematically leave nothing over. A
     * negative carbohydrate target would be nonsense on a progress bar, so it floors at zero.
     */
    @Test
    @DisplayName("carbohydrate never goes negative, however the numbers fall")
    void carbohydrateNeverGoesNegative() {
        assertThat(targets.forProfile(profile("35", "140", LocalDate.of(2010, 1, 1))).carbsG())
                .isNotNegative();
    }

    // ---------- the athlete's own ceilings ----------

    /**
     * The point of the whole feature: the estimate is a starting point, not a verdict. Somebody
     * eating 2 g/kg of protein knows something about themselves the formula does not.
     */
    @Test
    @DisplayName("one overridden field replaces only itself")
    void overrideReplacesOneFieldAtATime() {
        var derived = targets.forProfile(profile("80", "180", LocalDate.of(1990, 5, 1)));

        var own = new MacroTargetForm(null, 200, null, null, null);
        var result = derived.overriddenBy(own);

        assertThat(result.proteinG()).isEqualTo(200);
        assertThat(result.kcal()).isEqualTo(derived.kcal());
        assertThat(result.carbsG()).isEqualTo(derived.carbsG());
        assertThat(result.fatG()).isEqualTo(derived.fatG());
        assertThat(result.waterMl()).isEqualTo(derived.waterMl());
    }

    /**
     * Clearing a box has to mean "work it out for me" and not "set it to nothing" - that is the
     * state an athlete lands in the first time they change their mind.
     */
    @Test
    @DisplayName("an empty override changes nothing")
    void emptyOverrideKeepsEveryDerivedFigure() {
        var derived = targets.forProfile(profile("80", "180", LocalDate.of(1990, 5, 1)));

        assertThat(derived.overriddenBy(new MacroTargetForm())).isEqualTo(derived);
        assertThat(derived.overriddenBy(null)).isEqualTo(derived);
    }

    /**
     * With no weight there is no estimate, but an athlete who types their own energy target still
     * gets a bar for it - better than telling them to fill in a profile field to see a number they
     * already know.
     */
    @Test
    @DisplayName("an override stands on its own when there is no estimate to override")
    void overrideWorksWithoutAProfile() {
        var none = targets.forProfile(profile(null, "180", LocalDate.of(1990, 5, 1)));
        assertThat(none.exist()).isFalse();

        var result = none.overriddenBy(new MacroTargetForm(2500, null, null, null, null));

        assertThat(result.exist()).isTrue();
        assertThat(result.kcal()).isEqualTo(2500);
        assertThat(result.proteinG()).isNull();
    }

    /**
     * The bounds are sanity, not advice: they exist to catch a typed extra zero, which is why 200 g
     * of protein passes and 2000 g does not.
     */
    @Test
    @DisplayName("plausible ceilings are accepted and a typed extra zero is not")
    void rejectsOnlyTheImplausible() {
        assertThat(NutritionTargets.reject(new MacroTargetForm(3000, 200, 450, 90, 3500))).isNull();
        assertThat(NutritionTargets.reject(new MacroTargetForm())).isNull();

        assertThat(NutritionTargets.reject(new MacroTargetForm(null, 2000, null, null, null)))
                .isEqualTo("nutrition.targets.error.range");
        assertThat(NutritionTargets.reject(new MacroTargetForm(80_000, null, null, null, null)))
                .isEqualTo("nutrition.targets.error.range");
        // Below the floor as well as above the ceiling: 100 kcal a day is a typo, not a diet.
        assertThat(NutritionTargets.reject(new MacroTargetForm(100, null, null, null, null)))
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

        var maintenance = targets.forProfile(athlete);
        var cutting = targets.forProfile(athlete, List.of(AthleteGoal.WEIGHT_LOSS));

        assertThat(cutting.kcal()).isLessThan(maintenance.kcal());
        // 15%, which is roughly half a kilo a week: a deficit is a rate, and the sustainable one is
        // small enough to keep the sessions this application exists to support.
        assertThat(cutting.kcal()).isEqualTo(Math.round(maintenance.kcal() * 0.85f));
        // And more protein, not less. Eating under maintenance is exactly when the body takes the
        // difference out of muscle unless there is enough protein for it not to.
        assertThat(cutting.proteinG()).isGreaterThan(maintenance.proteinG());
    }

    @Test
    @DisplayName("the weight-gain goal goes the other way, by less")
    void aSurplusIsSmaller() {
        AthleteProfile athlete = profile("78", "178", LocalDate.of(1995, 4, 12));

        var maintenance = targets.forProfile(athlete);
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
                .isEqualTo(targets.forProfile(athlete).kcal());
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

        assertThat(cutting.kcal()).isGreaterThanOrEqualTo(targets.restingKcal(athlete));
    }

    /** No goals at all is the behaviour every existing caller had, and it must not have moved. */
    @Test
    @DisplayName("without goals the estimate is exactly what it always was")
    void noGoalsChangesNothing() {
        AthleteProfile athlete = profile("78", "178", LocalDate.of(1995, 4, 12));

        assertThat(targets.forProfile(athlete, List.of()).kcal())
                .isEqualTo(targets.forProfile(athlete).kcal());
    }
}
