package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.koraei.dto.AthleteProfile;
import app.koraei.model.SupportedLanguage;
import app.koraei.model.Theme;
import java.math.BigDecimal;
import java.time.LocalDate;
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
                null, null, SupportedLanguage.ITALIAN, Theme.DARK);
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
}
