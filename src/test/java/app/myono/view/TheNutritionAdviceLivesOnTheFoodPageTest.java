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
 * Il parere del coach sul cibo vive su {@code /diet}, con il monitor (taglio 6, 26/09).
 *
 * <p>Il parere del mattino si scrive la prima volta che si apre Alimentazione dopo le 04:00 - non la home:
 * chi non apre mai la pagina del cibo non lo paga. La pagina chiede al servizio una cosa sola, se il
 * riquadro del cibo è da scrivere ({@code DashboardCommentService.nutritionAdviceDue}: la riga salvata, il
 * giorno di alimentazione, le scritture rimaste), senza il riepilogo della home né le sue impronte
 * (critica del server, E2). La prova rende la pagina con il riempitore <b>vero</b> e guarda
 * l'{@code hx-trigger} nel markup, non un attributo del modello (E1: il riempitore che rimetteva
 * {@code boxPending} vuoto spegneva la richiesta del mattino, e una prova sul modello non lo vedeva).
 */
class TheNutritionAdviceLivesOnTheFoodPageTest {

    @Test
    @DisplayName("da scrivere: il riquadro lo chiede mentre la pagina si disegna")
    void dueIsAsked() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.comments.nutritionAdviceDue(BodyPages.ATHLETE, BodyPages.NOW)).thenReturn(true);

        String coach = TemplatePages.element(BodyPages.render("diet/index", diet.get(Map.of()).model()),
                "id=\"comment-nutrition\"");

        assertThat(coach).as("la richiesta della pagina dice che è sua: il servizio ricontrolla se è ancora dovuto")
                .contains("hx-post=\"/dashboard/comment/nutrition?auto=true\"").contains("hx-trigger=\"load");
    }

    /**
     * Il bottone chiede uno sguardo nuovo, e non porta il segno della richiesta automatica: con il segno il
     * servizio risponderebbe con il parere del mattino, e il bottone sembrerebbe rotto (verifica del
     * server, B1).
     */
    @Test
    @DisplayName("il bottone «Come sto andando oggi?» non si dice automatico")
    void theButtonIsNotAutomatic() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.comments.nutritionAdviceDue(BodyPages.ATHLETE, BodyPages.NOW)).thenReturn(false);

        // Dal 30/09 il bottone e' una tessera sua, fuori dalla carta del parere che la risposta sostituisce.
        String coach = TemplatePages.element(BodyPages.render("diet/index", diet.get(Map.of()).model()),
                "class=\"nutrition-ask\"");

        assertThat(coach).contains("Come sto andando oggi?")
                .contains("action=\"/dashboard/comment/nutrition\"")
                .contains("hx-post=\"/dashboard/comment/nutrition\"")
                .doesNotContain("auto=true");
    }

    /**
     * Un pasto registrato mentre il parere del mattino è in attesa (i 4,2 secondi del ritardo) o in volo:
     * la risposta scambia {@code #nutrition}, e la carta del coach ci sta dentro. Prima lo scambio toglieva
     * il segnaposto - il parere non si scriveva fino alla prossima apertura - o la risposta arrivava su un
     * elemento che non c'era più, pagata e non vista (verifica del server, B2). Ora, finché il parere è da
     * scrivere, la carta del coach arriva con {@code hx-preserve}: htmx tiene quella che c'è, con la sua
     * richiesta; quando è scritto, arriva quella nuova, con il parere.
     */
    @Test
    @DisplayName("un pasto registrato mentre il parere del mattino è in attesa non lo toglie dalla pagina")
    void aMealDoesNotDropTheMorningAdvice() throws Exception {
        for (boolean due : new boolean[] {true, false}) {
            BodyPages.Food food = new BodyPages.Food();
            when(food.comments.nutritionAdviceDue(BodyPages.ATHLETE, BodyPages.NOW)).thenReturn(due);
            when(food.nutrition.log(org.mockito.ArgumentMatchers.eq(BodyPages.ATHLETE), org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                    .thenReturn(app.myono.dto.MealLogged.ok());

            org.springframework.test.web.servlet.MvcResult swap = food.mvc.perform(
                    org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/nutrition")
                            .param("meal", "pane e marmellata").header("HX-Request", "true")).andReturn();

            String card = BodyPages.Food.card(swap.getModelAndView().getViewName(), swap.getModelAndView().getModel());
            String coach = TheWeightSheetComesBackAsTypedTest.opening(
                    TemplatePages.element(card, "id=\"nutrition-coach\""));
            assertThat(coach).contains("id=\"nutrition-coach\"");
            if (due) {
                assertThat(coach).as("da scrivere: htmx tiene la carta che c'è").containsPattern("\\bhx-preserve=\"true\"");
            } else {
                assertThat(coach).as("scritto: arriva la carta nuova").doesNotContain("hx-preserve");
            }
        }
        String page = TemplatePages.element(BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model()),
                "id=\"nutrition-coach\"");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(page)).as("la pagina intera non ha niente da tenere")
                .doesNotContain("hx-preserve");
    }

    @Test
    @DisplayName("già scritto: niente richiesta")
    void notDueIsNotAsked() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.comments.nutritionAdviceDue(BodyPages.ATHLETE, BodyPages.NOW)).thenReturn(false);

        String coach = TemplatePages.element(BodyPages.render("diet/index", diet.get(Map.of()).model()),
                "id=\"comment-nutrition\"");

        assertThat(coach).isNotEmpty().doesNotContain("hx-trigger");
    }

    @Test
    @DisplayName("la spiegazione dice che il parere arriva aprendo Alimentazione")
    void theExplainerSaysWhere() throws IOException {
        for (String bundle : new String[] {"messages_it.properties", "messages.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(Path.of("src/main/resources/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            assertThat(messages.getProperty("explain.nutrition.advice")).as(bundle)
                    .containsIgnoringCase(bundle.contains("_it") ? "Alimentazione" : "Food");
        }
    }
}
