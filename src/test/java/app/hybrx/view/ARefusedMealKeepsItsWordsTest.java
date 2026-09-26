package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.MealCorrectionForm;
import app.hybrx.dto.MealLogged;
import app.hybrx.dto.TextLimits;

/**
 * Un pasto respinto non perde le parole scritte, e una correzione respinta torna aperta con il testo
 * nuovo (taglio 6, D3, 26/09).
 *
 * <p><b>Prima.</b> Dopo lo scambio il campo del pasto tornava vuoto - il frammento lo rendeva senza
 * {@code value} - e la piega del pasto si apriva con la frase in cima alla carta, sopra le barre; la
 * risposta del server a un pasto di 420 caratteri era la carta con «È più lungo di quanto serva…» e
 * senza il testo. Una correzione respinta tornava chiusa, con dentro la descrizione di prima. Letto nel
 * codice (sull'app di prova il modello non c'è, e il modulo non si disegna): qui la carta la rende il
 * controller vero, con la stima disponibile.
 *
 * <p><b>E quello che torna è tagliato</b> (critica del server, E4): il modulo del pasto è multipart, e il
 * tetto dei 256 KB dei moduli non vale; senza taglio un testo da un megabyte tornava intero nel flash
 * della sessione e nella pagina. Si tiene un carattere oltre il campo, così il rifiuto resta un rifiuto.
 */
class ARefusedMealKeepsItsWordsTest {

    private static final String TOO_LONG = "pasta al pomodoro e pollo ".repeat(40_000);

    @Test
    @DisplayName("con lo script: il pasto respinto torna nel campo, con la piega aperta e la frase dentro")
    void aRefusedMealKeepsItsWords() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any()))
                .thenReturn(MealLogged.failed("nutrition.error.tooLong"));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = food.controller.logMeal(TOO_LONG, null, "true", model, new RedirectAttributesModelMap());
        String card = BodyPages.Food.card(view, model);

        String fold = TemplatePages.element(card, "<details class=\"meal-log\"");
        assertThat(fold).startsWith("<details class=\"meal-log\" open");
        assertThat(fold).containsPattern("<p class=\"alert alert-error\"[^>]*data-arrive-here[^>]*>È più lungo");
        assertThat(TheBodyWeightTakesACommaTest.field(fold, "meal"))
                .contains("value=\"" + TOO_LONG.substring(0, TextLimits.MEAL_TEXT + 1) + "\"");
    }

    @Test
    @DisplayName("con lo script: la correzione respinta torna aperta, con il testo nuovo e la frase dentro")
    void aRefusedCorrectionComesBackOpen() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.correct(eq(BodyPages.ATHLETE), eq(BodyPages.Food.RISO), any()))
                .thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = food.controller.correct(BodyPages.Food.RISO,
                new MealCorrectionForm("Riso, pollo e zucchine, 200 g di riso"), "true", model,
                new RedirectAttributesModelMap());
        String card = BodyPages.Food.card(view, model);

        String row = TemplatePages.element(card, "id=\"meal-desc-" + BodyPages.Food.RISO + "\"");
        assertThat(row).contains("Riso, pollo e zucchine, 200 g di riso");
        String fold = card.substring(card.lastIndexOf("<details class=\"meal-edit\"",
                card.indexOf("id=\"meal-desc-" + BodyPages.Food.RISO + "\"")));
        assertThat(fold).startsWith("<details class=\"meal-edit\" open");
        assertThat(fold.substring(0, fold.indexOf("</details>")))
                .containsPattern("<p class=\"alert alert-error\"[^>]*data-arrive-here[^>]*>Non è stato possibile");
        String other = card.substring(card.lastIndexOf("<details class=\"meal-edit\"",
                card.indexOf("id=\"meal-desc-" + BodyPages.Food.YOGURT + "\"")));
        assertThat(other).as("e l'altro pasto resta chiuso, con la sua descrizione")
                .startsWith("<details class=\"meal-edit\">");
    }

    @Test
    @DisplayName("senza script: il flash porta il testo, tagliato un carattere oltre il campo, e dice quale piega")
    void withoutAScriptTheFlashCarriesTheWords() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any()))
                .thenReturn(MealLogged.failed("nutrition.error.tooLong"));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        food.controller.logMeal(TOO_LONG, null, null, new ExtendedModelMap(), redirect);

        assertThat(new java.util.HashMap<String, Object>(redirect.getFlashAttributes())).containsEntry("nutritionError", "nutrition.error.tooLong")
                .containsEntry("nutritionSheet", "pasto");
        assertThat((String) redirect.getFlashAttributes().get("mealTyped")).hasSize(TextLimits.MEAL_TEXT + 1);

        when(food.nutrition.correct(eq(BodyPages.ATHLETE), eq(BodyPages.Food.RISO), any()))
                .thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        RedirectAttributesModelMap fixed = new RedirectAttributesModelMap();
        food.controller.correct(BodyPages.Food.RISO, new MealCorrectionForm(TOO_LONG), null,
                new ExtendedModelMap(), fixed);
        assertThat(new java.util.HashMap<String, Object>(fixed.getFlashAttributes())).containsEntry("nutritionSheet", "fix-" + BodyPages.Food.RISO);
        assertThat((String) fixed.getFlashAttributes().get("fixTyped")).hasSize(TextLimits.MEAL_TEXT + 1);
    }
}
