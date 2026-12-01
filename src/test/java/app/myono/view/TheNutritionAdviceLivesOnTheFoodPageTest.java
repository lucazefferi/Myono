package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il parere del coach sul cibo vive su {@code /diet}, con il monitor (taglio 6, 26/09), e dal 01/12 lo scrive solo il suo
 * bottone (Davide: <i>«Alimentazione deve essere a zero. Solo se l'utente clicca "come sto andando"»</i>). Fino ad allora la
 * pagina chiedeva da sola il parere del mattino, la prima volta dopo le 04:00, e uno scambio della carta lo teneva con
 * {@code hx-preserve} mentre aspettava. La prova rende la pagina con il riempitore <b>vero</b> e guarda il markup, non un
 * attributo del modello: una richiesta automatica è un {@code hx-trigger} nella pagina.
 */
class TheNutritionAdviceLivesOnTheFoodPageTest {

    @Test
    @DisplayName("la pagina del cibo non chiede il parere da sola: nessun hx-trigger sulla carta del coach")
    void nothingIsAskedByItself() {
        BodyPages.Diet diet = new BodyPages.Diet();

        String coach = TemplatePages.element(BodyPages.render("diet/index", diet.get(Map.of()).model()),
                "id=\"comment-nutrition\"");

        assertThat(coach).isNotEmpty().doesNotContain("hx-trigger").doesNotContain("auto=true");
    }

    /**
     * Il bottone chiede uno sguardo nuovo, e non porta il segno della richiesta automatica: con il segno il servizio non
     * scriverebbe niente (dal 01/12 una richiesta automatica del cibo riceve quello che c'è), e il bottone sembrerebbe rotto.
     */
    @Test
    @DisplayName("il bottone «Come sto andando oggi?» non si dice automatico")
    void theButtonIsNotAutomatic() {
        BodyPages.Diet diet = new BodyPages.Diet();

        // Dal 30/09 il bottone e' una tessera sua, fuori dalla carta del parere che la risposta sostituisce.
        String coach = TemplatePages.element(BodyPages.render("diet/index", diet.get(Map.of()).model()),
                "class=\"nutrition-ask\"");

        assertThat(coach).contains("Come sto andando oggi?")
                .contains("action=\"/dashboard/comment/nutrition\"")
                .contains("hx-post=\"/dashboard/comment/nutrition\"")
                .doesNotContain("auto=true");
    }

    /** Senza un parere del mattino in attesa non c'è niente da tenere: lo scambio dopo un pasto porta la carta com'è. */
    @Test
    @DisplayName("un pasto registrato scambia la carta del coach senza niente da tenere")
    void aMealSwapKeepsNothing() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(org.mockito.ArgumentMatchers.eq(BodyPages.ATHLETE), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(app.myono.dto.MealLogged.ok());

        org.springframework.test.web.servlet.MvcResult swap = food.mvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/nutrition")
                        .param("meal", "pane e marmellata").header("HX-Request", "true")).andReturn();

        String card = BodyPages.Food.card(swap.getModelAndView().getViewName(), swap.getModelAndView().getModel());
        String coach = TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(card, "id=\"nutrition-coach\""));
        assertThat(coach).contains("id=\"nutrition-coach\"").doesNotContain("hx-preserve");
    }

    @Test
    @DisplayName("la spiegazione dice che il parere si chiede con il bottone")
    void theExplainerSaysHow() throws IOException {
        for (String bundle : new String[] {"messages_it.properties", "messages.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(Path.of("src/main/resources/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            assertThat(messages.getProperty("explain.nutrition.advice")).as(bundle)
                    .contains(messages.getProperty("nutrition.assessSoFar"));
        }
    }
}
