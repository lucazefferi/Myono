package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Il foglio «Pesati oggi» (14b): si apre dal comando, da {@code ?pesa} anche senza script, e un rifiuto
 * lo riapre com'era scritto con la frase dentro (taglio 6, 26/09).
 *
 * <p>Le regole dei fogli che il server manda aperti ({@code src/main/resources/CLAUDE.md}): l'ancora è
 * l'id del foglio (critica della pagina, E4: {@code #pesa} che non puntava a niente), la X è un
 * collegamento alla pagina senza il parametro, e il foglio dice quale parametro togliere dall'indirizzo;
 * un foglio aperto per volta.
 */
class TheWeightSheetComesBackAsTypedTest {

    @Test
    @DisplayName("senza niente, il foglio c'è ed è chiuso")
    void closedByDefault() {
        String sheet = sheet(BodyPages.render("weight/index", new BodyPages.Weight().get(Map.of()).model()), "pesa");

        assertThat(opening(sheet)).doesNotContain(" open").doesNotContain("data-sheet-autoopen");
        assertThat(sheet).contains("<h2>Pesati oggi</h2>").contains("name=\"weightKg\"")
                .contains("Una misura al giorno").contains("Ultima pesata: 25/09 · 62,0 kg");
    }

    @Test
    @DisplayName("?pesa lo apre, con la X-collegamento e il parametro da togliere")
    void theParameterOpensIt() {
        String sheet = sheet(BodyPages.render("weight/index",
                new BodyPages.Weight().get(Map.of(), "pesa", "true").model()), "pesa");

        assertThat(opening(sheet)).contains("open").contains("data-sheet-autoopen")
                .contains("data-sheet-autoopen-drop=\"pesa\"");
        assertThat(sheet).containsPattern("<a class=\"orb-x\" data-sheet-close href=\"/weight\"");
    }

    @Test
    @DisplayName("un rifiuto lo riapre, con il valore scritto e la frase dentro al foglio")
    void aRefusalReopensIt() {
        BodyPages.Weight server = new BodyPages.Weight();
        // 625 ha la forma di un peso: lo rifiuta la scala del servizio, come fa quello vero.
        org.mockito.Mockito.when(server.weights.record(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn("weight.error.range");
        BodyPages.Answer refused = BodyPages.perform(server.mvc,
                MockMvcRequestBuilders.post("/weight").param("weightKg", "625"));
        assertThat(refused.redirect()).isEqualTo("/weight?pesa=true#pesa");

        String page = BodyPages.render("weight/index", server.get(refused.flash(), "pesa", "true").model());
        String sheet = sheet(page, "pesa");
        assertThat(opening(sheet)).contains("open");
        assertThat(sheet).containsPattern("<p class=\"alert alert-error\" data-arrive-here>Quel numero non è un peso");
        assertThat(TheBodyWeightTakesACommaTest.field(sheet, "weightKg")).contains("value=\"625\"");
        assertThat(page.substring(0, page.indexOf("<dialog"))).as("e non fuori dal foglio")
                .doesNotContain("Quel numero non è un peso");
    }

    @Test
    @DisplayName("?promemoria apre il foglio dei giorni; con tutti e due i parametri se ne apre uno")
    void oneSheetAtATime() {
        String page = BodyPages.render("weight/index",
                new BodyPages.Weight().get(Map.of(), "promemoria", "true").model());
        assertThat(opening(sheet(page, "promemoria"))).contains("open").contains("data-sheet-autoopen-drop=\"promemoria\"");
        assertThat(opening(sheet(page, "pesa"))).doesNotContain(" open");
        assertThat(sheet(page, "promemoria")).contains("name=\"days\"").contains("Lascia tutti i giorni deselezionati");

        String both = BodyPages.render("weight/index",
                new BodyPages.Weight().get(Map.of(), "pesa", "true", "promemoria", "true").model());
        assertThat(both.split("data-sheet-autoopen=", -1).length - 1).as("un foglio aperto per volta").isEqualTo(1);
    }

    @Test
    @DisplayName("il promemoria salvato torna sulla riga delle impostazioni")
    void theReminderComesBackToItsRow() {
        BodyPages.Weight server = new BodyPages.Weight();
        BodyPages.Answer saved = BodyPages.perform(server.mvc,
                MockMvcRequestBuilders.post("/weight/reminders").param("days", "MONDAY"));
        assertThat(saved.redirect()).isEqualTo("/weight#impostazioni");
    }

    static String sheet(String page, String id) {
        String sheet = TemplatePages.element(page, "<dialog class=\"checkin-dialog\" id=\"" + id + "\"");
        assertThat(sheet).as("il foglio " + id).isNotEmpty();
        return sheet;
    }

    static String opening(String element) {
        return element.substring(0, element.indexOf('>') + 1);
    }
}
