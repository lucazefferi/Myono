package app.hybrx.view;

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

import app.hybrx.dto.TextLimits;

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

        assertThat(answer.redirect()).isEqualTo("/diet#pasto-MONDAY-1");
        String page = BodyPages.render("diet/index", diet.get(answer.flash()).model());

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

    @Test
    @DisplayName("ogni modulo porta l'istante della scheda a piena precisione, e rimandato così com'è passa")
    void theFormCarriesTheVersion() throws Exception {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String page = BodyPages.render("diet/index", diet.get(Map.of()).model());

        assertThat(page).containsPattern("name=\"writtenAt\"\\s+value=\""
                + java.util.regex.Pattern.quote(BodyPages.Diet.WRITTEN.toString()) + "\"");
        assertThat(BodyPages.Diet.WRITTEN.toString()).as("con i microsecondi").endsWith(".123456Z");
    }
}
