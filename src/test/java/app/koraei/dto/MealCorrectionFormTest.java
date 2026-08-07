package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What an athlete may write over a model's guess.
 *
 * <p>This form is the second door onto columns that previously had one. The estimator throws away a
 * reply claiming 40 000 kcal, because a figure like that is a misread label rather than a meal and
 * storing it would make every total for the day meaningless. A correction form that accepted what the
 * estimator refuses would be a way in for exactly the same nonsense, typed instead of generated — so
 * both doors use one set of ceilings, and these tests are what hold them together.
 */
class MealCorrectionFormTest {

    private static MealCorrectionForm form(String description, Integer kcal, String grams,
            Integer waterMl) {
        BigDecimal macro = grams == null ? null : new BigDecimal(grams);
        return new MealCorrectionForm(description, kcal, macro, macro, macro, waterMl);
    }

    // ---------- the description ----------

    /**
     * The common correction is a number, and retyping the meal to fix one is friction for nothing.
     * Worse, a blank field that blanked the row would take away the only thing that makes the figures
     * reviewable at all.
     */
    @Test
    @DisplayName("an empty description keeps the one already stored")
    void aBlankDescriptionChangesNothing() {
        assertThat(form(null, 400, null, null).cleanDescription("150 g di pasta"))
                .isEqualTo("150 g di pasta");
        assertThat(form("   ", 400, null, null).cleanDescription("150 g di pasta"))
                .isEqualTo("150 g di pasta");
    }

    @Test
    @DisplayName("a typed description replaces it, trimmed")
    void aTypedDescriptionWins() {
        assertThat(form("  100 g di pasta  ", 400, null, null).cleanDescription("150 g di pasta"))
                .isEqualTo("100 g di pasta");
    }

    @Test
    @DisplayName("a description longer than the column is cut, not refused")
    void anOverlongDescriptionIsCut() {
        String pasted = "x".repeat(MealEstimate.MAX_DESCRIPTION + 200);

        assertThat(form(pasted, null, null, null).cleanDescription("something"))
                .hasSize(MealEstimate.MAX_DESCRIPTION);
    }

    // ---------- the figures ----------

    @Test
    @DisplayName("figures inside the range are kept as typed")
    void plausibleFiguresSurvive() {
        MealCorrectionForm corrected = form("100 g di pasta", 350, "42.5", 250);

        assertThat(corrected.kcal()).isEqualTo(350);
        assertThat(corrected.carbsG()).isEqualByComparingTo("42.5");
        assertThat(corrected.waterMl()).isEqualTo(250);
    }

    /**
     * Empty is a real answer and is not zero. An athlete who knows the calories and has no idea about
     * the fat should leave fat blank — which the column already records as "not known" — rather than
     * write a nought that drags the day's total down and looks measured.
     */
    @Test
    @DisplayName("an empty box means not known, and stays not known")
    void emptyStaysNull() {
        MealCorrectionForm corrected = form("100 g di pasta", 350, null, null);

        assertThat(corrected.carbsG()).isNull();
        assertThat(corrected.proteinG()).isNull();
        assertThat(corrected.waterMl()).isNull();
    }

    @Test
    @DisplayName("the estimator's ceilings apply to what is typed too")
    void theSameCeilingsAsTheEstimator() {
        assertThat(form("x", MealEstimate.MAX_KCAL + 1, null, null).kcal())
                .as("40 000 kcal is a misread whether a model wrote it or a thumb did")
                .isNull();
        assertThat(form("x", null, "2000.1", null).carbsG()).isNull();
        assertThat(form("x", null, null, MealEstimate.MAX_WATER_ML + 1).waterMl()).isNull();
    }

    @Test
    @DisplayName("a negative figure is dropped rather than stored")
    void negativesAreDropped() {
        assertThat(form("x", -5, "-1", -10).kcal()).isNull();
        assertThat(form("x", -5, "-1", -10).fatG()).isNull();
        assertThat(form("x", -5, "-1", -10).waterMl()).isNull();
    }

    /** One decimal, like the column: nobody corrects a meal to a thousandth of a gram. */
    @Test
    @DisplayName("grams are rounded to what the column holds")
    void gramsMatchTheColumn() {
        assertThat(form("x", null, "42.449", null).proteinG()).isEqualByComparingTo("42.4");
        assertThat(form("x", null, "42.45", null).proteinG()).isEqualByComparingTo("42.5");
    }
}
