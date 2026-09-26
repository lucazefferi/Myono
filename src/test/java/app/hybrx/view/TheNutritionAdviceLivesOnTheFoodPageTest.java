package app.hybrx.view;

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
        when(diet.food.comments.nutritionAdviceDue(BodyPages.ATHLETE)).thenReturn(true);

        String coach = TemplatePages.element(BodyPages.render("diet/index", diet.get(Map.of()).model()),
                "id=\"comment-nutrition\"");

        assertThat(coach).contains("hx-post=\"/dashboard/comment/nutrition\"").contains("hx-trigger=\"load");
    }

    @Test
    @DisplayName("già scritto: niente richiesta")
    void notDueIsNotAsked() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.comments.nutritionAdviceDue(BodyPages.ATHLETE)).thenReturn(false);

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
