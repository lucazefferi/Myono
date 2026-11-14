package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.dto.MealLogged;
import app.myono.dto.TextLimits;

/**
 * Un pasto respinto non perde le parole scritte, e una correzione respinta torna aperta con il testo
 * nuovo (taglio 6, D3, 26/09).
 *
 * <p><b>Prima.</b> Dopo lo scambio il campo del pasto tornava vuoto - il frammento lo rendeva senza
 * {@code value} - e la piega del pasto si apriva con la frase in cima alla carta, sopra le barre; la
 * risposta del server a un pasto di 420 caratteri era la carta con «È più lungo di quanto serva…» e
 * senza il testo. Una correzione respinta tornava chiusa, con dentro la descrizione di prima.
 *
 * <p><b>Riscritta con il ridisegno</b> (lo stesso giorno): il pasto e la correzione sono fogli, e con lo
 * script un rifiuto <b>non scambia il foglio</b> - le parole restano dove l'atleta le ha scritte, e il
 * server manda la sola frase (lo prova {@link AMealIsASheetTest}). Senza script le parole viaggiano nel
 * flash, e {@code /diet} riapre il foglio con quelle dentro. Qui la seconda strada, con la pagina vera.
 *
 * <p><b>E quello che torna è tagliato</b> (critica del server, E4): il modulo del pasto è multipart, e il
 * tetto dei 256 KB dei moduli non vale; senza taglio un testo da un megabyte tornava intero nel flash
 * della sessione e nella pagina. Si tiene un carattere oltre il campo, così il rifiuto resta un rifiuto.
 */
class ARefusedMealKeepsItsWordsTest {

    private static final String TOO_LONG = "pasta al pomodoro e pollo ".repeat(40_000);

    @Test
    @DisplayName("con lo script il foglio non si scambia: il server manda la sola frase, non la carta con il campo vuoto")
    void withAScriptTheSheetStays() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.tooLong"));

        MvcResult answer = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition")
                .param("meal", TOO_LONG).header("HX-Request", "true")).andReturn();

        assertThat(answer.getModelAndView().getViewName()).isEqualTo("fragments/nutrition-card :: sheetError");
        assertThat(answer.getModelAndView().getModel()).doesNotContainKey("nutrition")
                .as("niente testo nella risposta: resta quello del foglio").doesNotContainKey("mealTyped");
    }

    @Test
    @DisplayName("senza script il pasto respinto torna nel foglio riaperto, con le parole tagliate un carattere oltre il campo")
    void withoutAScriptTheWordsComeBack() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.tooLong"));

        BodyPages.Answer refused = BodyPages.perform(food.mvc,
                MockMvcRequestBuilders.multipart("/nutrition").param("meal", TOO_LONG));

        assertThat(refused.flash()).containsEntry("nutritionError", "nutrition.error.tooLong")
                .containsEntry("nutritionSheet", "pasto");
        assertThat((String) refused.flash().get("mealTyped")).hasSize(TextLimits.MEAL_TEXT + 1);
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(
                BodyPages.render("diet/index", new BodyPages.Diet().get(refused.flash(), "pasto", "true").model()), "pasto");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(sheet)).contains("open");
        assertThat(sheet).containsPattern("<p class=\"alert alert-error\" data-arrive-here>È più lungo");
        assertThat(TheBodyWeightTakesACommaTest.field(sheet, "meal"))
                .contains("value=\"" + TOO_LONG.substring(0, TextLimits.MEAL_TEXT + 1) + "\"");
    }

    @Test
    @DisplayName("senza script la correzione respinta torna nel suo foglio, aperto, con il testo nuovo e la frase dentro")
    void aRefusedCorrectionComesBackOpen() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.correct(eq(BodyPages.ATHLETE), eq(BodyPages.Food.RISO), any()))
                .thenReturn(MealLogged.failed("nutrition.error.providerDown"));

        BodyPages.Answer refused = BodyPages.perform(food.mvc, MockMvcRequestBuilders
                .post("/nutrition/" + BodyPages.Food.RISO + "/correct")
                .param("description", "Riso, pollo e zucchine, 200 g di riso"));

        assertThat(refused.flash()).containsEntry("nutritionSheet", "fix-" + BodyPages.Food.RISO);
        String page = BodyPages.render("diet/index",
                new BodyPages.Diet().get(refused.flash(), "correggi", BodyPages.Food.RISO.toString()).model());
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(page, "fix-" + BodyPages.Food.RISO);
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(sheet)).contains("open");
        assertThat(sheet).contains("Riso, pollo e zucchine, 200 g di riso")
                .containsPattern("<p class=\"alert alert-error\" data-arrive-here>Non è stato possibile");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(
                TheWeightSheetComesBackAsTypedTest.sheet(page, "fix-" + BodyPages.Food.YOGURT)))
                .as("e l'altro pasto resta chiuso").doesNotContain(" open");

        BodyPages.Answer huge = BodyPages.perform(food.mvc, MockMvcRequestBuilders
                .post("/nutrition/" + BodyPages.Food.RISO + "/correct").param("description", TOO_LONG));
        assertThat((String) huge.flash().get("fixTyped")).hasSize(TextLimits.MEAL_TEXT + 1);
    }
}
