package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.dto.TextLimits;

/**
 * Il pasto di una scheda alimentare respinto torna aperto com'era scritto, con la frase dentro (taglio
 * 6, D7a, 26/09).
 *
 * <p><b>Prima.</b> {@code /diet/meal} respinto (un alimento vuoto, una scheda cambiata) tornava su
 * {@code /diet} con la frase in cima alla pagina, la piega «Modifica» chiusa, e i campi com'erano nel
 * database: quello che l'atleta aveva appena scritto spariva. Ora il redirect porta all'ancora del
 * pasto, la sua piega nasce aperta, i campi hanno quello che era stato scritto (tagliato alla misura
 * dei campi più uno, S-201) e la frase è sopra al salva, con {@code data-arrive-here}.
 *
 * <p><b>E il modulo porta quando è stata scritta la scheda</b> (D7c): {@code writtenAt}, l'istante a
 * piena precisione ({@code Instant.toString()}), che il servizio confronta con quello della scheda
 * corrente. Scritto al secondo, ogni modifica normale sarebbe «la scheda è cambiata» (critica del
 * server, E7): la prova legge il campo dalla pagina resa e lo rimanda così com'è.
 */
class ADietMealEditComesBackAsTypedTest {

    @Test
    @DisplayName("un pasto respinto torna aperto, con l'alimento scritto e la frase sopra al salva")
    void aRefusedMealComesBackAsTyped() throws Exception {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());
        when(diet.store.updateMeal(eq(BodyPages.ATHLETE), anyString(), anyString(), anyInt(), anyString(),
                anyString(), any(), any())).thenReturn("diet.edit.error");

        var answer = BodyPages.perform(diet.mvc, MockMvcRequestBuilders.post("/diet/meal")
                .param("writtenAt", BodyPages.Diet.WRITTEN.toString())
                .param("day", "MONDAY").param("mealIndex", "1").param("name", "Pranzo della domenica")
                .param("food", "Riso integrale", "").param("amount", "100 g", "120 g")
                .param("alternative", "x".repeat(10_000)));

        assertThat(answer.redirect()).isEqualTo("/diet/piano#pasto-MONDAY-1");
        String page = BodyPages.render("diet/plan", diet.plan(answer.flash()).model());

        int at = page.indexOf("id=\"pasto-MONDAY-1\"");
        assertThat(at).as("l'ancora del pasto c'è").isGreaterThan(-1);
        String meal = TemplatePages.whole(page, page.lastIndexOf('<', at));
        String fold = TemplatePages.element(meal, "<details class=\"diet-edit\"");
        assertThat(fold).startsWith("<details class=\"diet-edit\" open");
        assertThat(fold).contains("value=\"Pranzo della domenica\"").contains("value=\"Riso integrale\"")
                .containsPattern("<p class=\"alert alert-error\"[^>]*data-arrive-here[^>]*>Non è stato possibile salvare");
        assertThat(fold).as("l'alternativa scritta torna, tagliata un carattere oltre la misura del campo, come ogni flash di un rifiuto")
                .contains(">" + "x".repeat(TextLimits.DIET_ALTERNATIVE + 1) + "</textarea>")
                .doesNotContain("x".repeat(TextLimits.DIET_ALTERNATIVE + 2));
        assertThat(page.substring(0, page.indexOf("diet-plan")))
                .as("e non in cima alla pagina").doesNotContain("Non è stato possibile salvare le modifiche");

        String other = TemplatePages.element(page, "id=\"pasto-MONDAY-0\"");
        assertThat(TemplatePages.element(other, "<details class=\"diet-edit\""))
                .as("gli altri pasti restano chiusi e com'erano").startsWith("<details class=\"diet-edit\">")
                .contains("value=\"Fiocchi d&#39;avena\"");
    }

    /**
     * Niente di scritto a mano arriva nell'indirizzo del redirect: il giorno solo se è un giorno della
     * settimana, l'indice mai sotto zero (il javadoc di {@code anchorOf} lo promette; verifica delle prove,
     * V24). Passando dal controller, con quello che un modulo scritto a mano può mandare.
     */
    @Test
    @DisplayName("l'ancora del redirect: un giorno vero, e mai il testo scritto o un indice negativo")
    void theAnchorIsNeverTyped() {
        for (String[] sent : new String[][] {
                {"<b>domenica</b>", "-3", "/diet/piano#pasto-ogni-0"},
                {" friday ", "2", "/diet/piano#pasto-FRIDAY-2"},
                {"", "1", "/diet/piano#pasto-ogni-1"}}) {
            BodyPages.Diet diet = new BodyPages.Diet();
            when(diet.store.updateMeal(eq(BodyPages.ATHLETE), any(), any(), anyInt(), any(), any(), any(), any()))
                    .thenReturn(null);

            var answer = BodyPages.perform(diet.mvc, MockMvcRequestBuilders.post("/diet/meal")
                    .param("writtenAt", BodyPages.Diet.WRITTEN.toString()).param("day", sent[0])
                    .param("mealIndex", sent[1]).param("name", "Pranzo").param("food", "Riso").param("amount", "100 g"));

            assertThat(answer.redirect()).as("«%s», %s", sent[0], sent[1]).isEqualTo(sent[2]);
        }
    }

    /**
     * Una scansione respinta torna nel suo foglio, aperto (verifica delle prove, V23): la frase nel flash apre
     * {@code ?scheda} anche senza il parametro, e prima di ogni altro parametro.
     */
    @Test
    @DisplayName("una scansione respinta riapre il foglio della scheda, con la frase dentro")
    void aRefusedScanReopensItsSheet() {
        BodyPages.Diet diet = new BodyPages.Diet();

        var page = diet.plan(Map.of("dietScanError", "diet.error.unavailable"), "obiettivi", "true");

        assertThat(page.model()).containsEntry("openSheet", "scheda");
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(BodyPages.render("diet/plan", page.model()), "scheda");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(sheet)).contains("open");
        assertThat(sheet).contains("La lettura delle foto non è disponibile");
    }

    @Test
    @DisplayName("ogni modulo porta l'istante della scheda a piena precisione, e rimandato così com'è passa")
    void theFormCarriesTheVersion() throws Exception {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String page = BodyPages.render("diet/plan", diet.plan(Map.of()).model());

        assertThat(page).containsPattern("name=\"writtenAt\"\\s+value=\""
                + java.util.regex.Pattern.quote(BodyPages.Diet.WRITTEN.toString()) + "\"");
        assertThat(BodyPages.Diet.WRITTEN.toString()).as("con i microsecondi").endsWith(".123456Z");
    }
}
