package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.koraei.dto.AthleteProfile;
import app.koraei.model.Accent;
import app.koraei.model.Background;
import app.koraei.model.Lifestyle;
import app.koraei.model.Sex;
import app.koraei.model.SupportedLanguage;
import app.koraei.model.Theme;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * BMI is arithmetic; the body-fat figure is an estimate that must refuse to guess.
 *
 * <p>The Navy numbers below are checked against the published equations rather than against whatever
 * this implementation happens to return, which is the only way a formula test is worth writing. The
 * cases that return null matter just as much: an estimate produced from a missing neck measurement
 * would be a number invented on the athlete's behalf, and this application would then be showing a
 * body-fat percentage it made up.
 */
class BodyCompositionTest {

    private final BodyComposition body = new BodyComposition();

    private static AthleteProfile profile(Sex sex, String heightCm, String weightKg,
            String waistCm, String neckCm, String hipCm) {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                weightKg == null ? null : new BigDecimal(weightKg),
                heightCm == null ? null : new BigDecimal(heightCm),
                null, SupportedLanguage.ENGLISH, Theme.DARK, Accent.PINK, Background.FULL, sex,
                Lifestyle.ACTIVE,
                waistCm == null ? null : new BigDecimal(waistCm),
                neckCm == null ? null : new BigDecimal(neckCm),
                hipCm == null ? null : new BigDecimal(hipCm), null, false);
    }

    @Test
    @DisplayName("BMI is weight over height squared, to one decimal")
    void computesBmi() {
        assertThat(body.bmi(profile(Sex.MALE, "180", "80", null, null, null)))
                .isEqualByComparingTo("24.7");
        assertThat(body.bmi(profile(Sex.FEMALE, "165", "58", null, null, null)))
                .isEqualByComparingTo("21.3");
    }

    @Test
    @DisplayName("no height or no weight, no BMI")
    void refusesBmiWithoutInputs() {
        assertThat(body.bmi(profile(Sex.MALE, null, "80", null, null, null))).isNull();
        assertThat(body.bmi(profile(Sex.MALE, "180", null, null, null, null))).isNull();
        assertThat(body.bmi(null)).isNull();
    }

    /**
     * 495 / (1.0324 - 0.19077·log10(waist - neck) + 0.15456·log10(height)) - 450, worked through by
     * hand for a 180 cm man with an 85 cm waist and a 38 cm neck: 16.1%.
     */
    @Test
    @DisplayName("the men's equation matches the published formula")
    void computesMaleBodyFat() {
        BigDecimal percent = body.bodyFatPercent(profile(Sex.MALE, "180", "80", "85", "38", null));

        double expected = 495 / (1.0324 - 0.19077 * Math.log10(85 - 38)
                + 0.15456 * Math.log10(180)) - 450;
        assertThat(percent.doubleValue()).isCloseTo(expected, Offset.offset(0.05));
        // 16.1% worked through by hand, which is the point of writing the number down: the assertion
        // above would pass against any implementation of that expression, including a wrong one.
        assertThat(percent).isEqualByComparingTo("16.1");
    }

    /** The women's equation is a different one, not the men's with a constant swapped. */
    @Test
    @DisplayName("the women's equation matches the published formula and needs the hip")
    void computesFemaleBodyFat() {
        BigDecimal percent = body.bodyFatPercent(profile(Sex.FEMALE, "165", "58", "72", "32", "96"));

        double expected = 495 / (1.29579 - 0.35004 * Math.log10(72 + 96 - 32)
                + 0.22100 * Math.log10(165)) - 450;
        assertThat(percent.doubleValue()).isCloseTo(expected, Offset.offset(0.05));
        assertThat(percent).isEqualByComparingTo("26.4");

        // Without the hip there is no figure at all, rather than the men's equation applied to a body
        // it was not fitted on.
        assertThat(body.bodyFatPercent(profile(Sex.FEMALE, "165", "58", "72", "32", null))).isNull();
    }

    @Test
    @DisplayName("a missing input means no estimate, and the interface is told which one")
    void refusesToGuess() {
        assertThat(body.bodyFatPercent(profile(null, "180", "80", "85", "38", null))).isNull();
        assertThat(body.bodyFatPercent(profile(Sex.MALE, "180", "80", null, "38", null))).isNull();
        assertThat(body.bodyFatPercent(profile(Sex.MALE, "180", "80", "85", null, null))).isNull();

        assertThat(body.missingForBodyFat(profile(null, "180", "80", "85", "38", null)))
                .isEqualTo("sex");
        assertThat(body.missingForBodyFat(profile(Sex.MALE, "180", "80", "85", null, null)))
                .isEqualTo("neck");
        assertThat(body.missingForBodyFat(profile(Sex.FEMALE, "165", "58", "72", "32", null)))
                .isEqualTo("hip");
        assertThat(body.missingForBodyFat(profile(Sex.MALE, "180", "80", "85", "38", null)))
                .isNull();
    }

    /**
     * A waist smaller than the neck, or a result off the end of the scale, means a tape was read
     * wrong. Nothing is better than a confident wrong number on a page about somebody's body.
     */
    @Test
    @DisplayName("an implausible measurement produces no figure rather than a clamped one")
    void refusesImplausibleInput() {
        assertThat(body.bodyFatPercent(profile(Sex.MALE, "180", "80", "36", "40", null))).isNull();
        assertThat(body.bodyFatPercent(profile(Sex.MALE, "180", "80", "39", "38", null))).isNull();
    }
}
