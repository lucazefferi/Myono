package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.UploadedImage;

/**
 * When typing a meal costs nothing, and when it must not.
 *
 * <p>Every meal logged spends one of the athlete's daily AI interactions, because the calories and
 * macros are a model's estimate. A training diary is mostly repeats — the same breakfast, the same
 * shake, the same 100 g of pasta — so the largest saving available anywhere in this application is
 * simply not asking twice. This is the rule that decides when two entries are the same question.
 *
 * <p>It is the only implementation of that rule. V32 adds the column and deliberately does not
 * backfill it, precisely so that nothing in SQL has to agree with what is asserted here.
 */
class MealReuseKeyTest {

    private static final List<UploadedImage> NO_PHOTOS = List.of();

    @Test
    @DisplayName("case, spacing and accents do not make it a different meal")
    void theSameMealTypedDifferently() {
        String canonical = NutritionService.reuseKey("100 g di pasta al ragu", NO_PHOTOS);

        assertThat(NutritionService.reuseKey("100 G DI PASTA AL RAGU", NO_PHOTOS))
                .isEqualTo(canonical);
        assertThat(NutritionService.reuseKey("100 g  di   pasta al ragu", NO_PHOTOS))
                .isEqualTo(canonical);
        assertThat(NutritionService.reuseKey("  100 g di pasta al ragu  ", NO_PHOTOS))
                .isEqualTo(canonical);
        // The one that matters in Italian, and the reason folding accents is worth two lines: the
        // same word is routinely typed both ways, and a cache that missed on this would miss on a
        // large share of real repeats.
        assertThat(NutritionService.reuseKey("100 g di pasta al ragù", NO_PHOTOS))
                .as("ragu and ragù are the same dinner")
                .isEqualTo(canonical);
    }

    @Test
    @DisplayName("a different meal is a different key")
    void differentMealsDoNotCollide() {
        assertThat(NutritionService.reuseKey("100 g di pasta", NO_PHOTOS))
                .isNotEqualTo(NutritionService.reuseKey("200 g di pasta", NO_PHOTOS));
        assertThat(NutritionService.reuseKey("pasta al ragu", NO_PHOTOS))
                .isNotEqualTo(NutritionService.reuseKey("pasta al pesto", NO_PHOTOS));
    }

    /**
     * A photograph has no key, and that is not a limitation to be worked around later.
     *
     * <p>Two plates that photograph alike are not the same meal, and there are no words to compare in
     * the first place. Reusing across photographs would mean an athlete's second dinner inheriting the
     * figures of their first because both were beige.
     */
    @Test
    @DisplayName("a photograph is never reused, with or without words beside it")
    void photographsAreNeverReused() {
        List<UploadedImage> plate = List.of(new UploadedImage("image/jpeg", new byte[10]));

        assertThat(NutritionService.reuseKey(null, plate)).isNull();
        assertThat(NutritionService.reuseKey("il mio pranzo", plate))
                .as("the words describe the photo rather than the food; the numbers came from the image")
                .isNull();
    }

    @Test
    @DisplayName("nothing typed is nothing to remember")
    void blankTextHasNoKey() {
        assertThat(NutritionService.reuseKey(null, NO_PHOTOS)).isNull();
        assertThat(NutritionService.reuseKey("", NO_PHOTOS)).isNull();
        assertThat(NutritionService.reuseKey("   ", NO_PHOTOS)).isNull();
    }

    /** As long as the column. A key longer than the field would fail the insert, not the lookup. */
    @Test
    @DisplayName("a very long description still produces a storable key")
    void theKeyFitsTheColumn() {
        assertThat(NutritionService.reuseKey("pollo ".repeat(200), NO_PHOTOS))
                .hasSizeLessThanOrEqualTo(300);
    }
}
