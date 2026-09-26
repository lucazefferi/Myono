package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

/**
 * Senza il modello, il monitor dice perché non si registra un pasto (taglio 6, D6, 26/09).
 *
 * <p><b>Prima.</b> Con la stima dei pasti non disponibile - nessun fornitore configurato, come sull'app
 * di prova - «Registra un pasto» spariva e nessuno diceva perché: i numeri e le barre, e nessun modo di
 * aggiungere un pasto né una parola. La frase è quella della stima non disponibile, corretta: diceva
 * «al momento», e l'unica strada che la dà è «nessun fornitore su questa installazione»
 * ({@code MealEstimateService}).
 */
class TheMonitorSaysWhenMealsCannotBeEstimatedTest {

    @Test
    @DisplayName("niente modello: una riga che lo dice, al posto del pasto")
    void theMonitorSaysSo() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.isEstimateAvailable()).thenReturn(false);
        ExtendedModelMap model = new ExtendedModelMap();
        food.filler.putOn(model, BodyPages.ATHLETE);

        String card = BodyPages.Food.card("fragments/nutrition-card :: nutritionCard", model);

        assertThat(card).doesNotContain("class=\"meal-log\"")
                .contains("La stima dei pasti non è disponibile su questa installazione.");
    }

    @Test
    @DisplayName("con il modello, niente frase")
    void withTheModelNothingIsSaid() {
        BodyPages.Food food = new BodyPages.Food();
        ExtendedModelMap model = new ExtendedModelMap();
        food.filler.putOn(model, BodyPages.ATHLETE);

        String card = BodyPages.Food.card("fragments/nutrition-card :: nutritionCard", model);

        assertThat(card).contains("class=\"meal-log\"").doesNotContain("non è disponibile su questa installazione");
    }
}
