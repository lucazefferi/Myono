package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What an athlete may change about a meal already logged.
 *
 * <p>The words, and only the words. This form used to carry the four macronutrient totals and the
 * calories as well, and whatever was typed into them was stored. Davide, of the dialog: <i>"quando
 * modifico un pasto registrato deve permettermi solo di modificare grammatura totale e testo, i macro
 * deve poi ricalcolarli lui. Nessuna modifica da solo i macro assunti se usa l'app apposta per
 * calcolarli"</i>.
 *
 * <p>It closes a hole as well as a piece of bad design. The estimator throws away a reply claiming
 * 40 000 kcal, because a figure like that is a misread label rather than a meal; this form was a
 * second door onto the same columns, and the two had to be kept in step by matching ceilings. There
 * is now one door.
 */
class MealCorrectionFormTest {

    /**
     * The correction is a change of words, and nothing else reaches the columns.
     *
     * <p>Read off the class rather than asserted about a value, because what is being pinned is the
     * absence of the other fields: a well-meaning future addition of a "just the calories" box is
     * exactly how this comes back.
     */
    @Test
    @DisplayName("the form carries the description and no figures at all")
    void nothingButTheWords() {
        for (Method method : MealCorrectionForm.class.getDeclaredMethods()) {
            assertThat(method.getName())
                    .as("a figure the athlete could type over an estimate")
                    .doesNotContain("Kcal").doesNotContain("kcal")
                    .doesNotContain("Protein").doesNotContain("Carbs")
                    .doesNotContain("Fat").doesNotContain("Water");
        }
    }

    /**
     * An empty field is not a correction.
     *
     * <p>Two things follow from keeping the existing text, and both matter. The row keeps the
     * description that makes its figures reviewable at all, and the service reads "unchanged" and
     * knows there is nothing to re-estimate — so opening the pencil and thinking better of it spends
     * nothing.
     */
    @Test
    @DisplayName("an empty description keeps the one already stored")
    void aBlankDescriptionChangesNothing() {
        assertThat(new MealCorrectionForm(null).cleanDescription("150 g di pasta"))
                .isEqualTo("150 g di pasta");
        assertThat(new MealCorrectionForm("   ").cleanDescription("150 g di pasta"))
                .isEqualTo("150 g di pasta");
    }

    @Test
    @DisplayName("a typed description replaces it, trimmed")
    void aTypedDescriptionWins() {
        assertThat(new MealCorrectionForm("  100 g di pasta  ").cleanDescription("150 g di pasta"))
                .isEqualTo("100 g di pasta");
    }

    /**
     * The grammage travels in the words, which is why this field has to hold a sentence.
     *
     * <p>A meal is routinely several foods with a weight each, and one total for that is not a usable
     * number: "150 g di carne di manzo grigliata e 100 g di hamburger di pollo" is the reported entry.
     */
    @Test
    @DisplayName("a meal of several foods with their weights is one description")
    void theWeightsLiveInTheWords() {
        String meal = "150 g di carne di manzo grigliata e 100 g di hamburger di pollo";

        assertThat(new MealCorrectionForm(meal).cleanDescription("qualcosa")).isEqualTo(meal);
    }

    @Test
    @DisplayName("a description longer than the column is cut, not refused")
    void anOverlongDescriptionIsCut() {
        String pasted = "x".repeat(MealEstimate.MAX_DESCRIPTION + 200);

        assertThat(new MealCorrectionForm(pasted).cleanDescription("something"))
                .hasSize(MealEstimate.MAX_DESCRIPTION);
    }
}
