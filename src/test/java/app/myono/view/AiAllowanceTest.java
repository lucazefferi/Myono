package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La barra di consumo nel menu (28/11, DECISIONI 2026-11-28): una sola, la spesa della settimana, per tutti. Fino al 28/11 qui
 * erano due numeri, le domande e i commenti, chiesti cosi': «metti un contatore delle interazioni rimanenti giornaliero, sia
 * commenti automatici che domande». Due riserve contate a numero di azioni; adesso conta quanto pesa ogni richiesta, e la
 * riserva e' una. Quello che la barra dice, resa, lo provano {@code UsageBarTest} e {@code TheLimitIsSeenTest}; qui dove sta e
 * che le frasi ci sono nelle due lingue.
 */
class AiAllowanceTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    @DisplayName("nel menu, sopra alle destinazioni, e non sulla home")
    void theBarIsAtTheTopOfTheDrawer() throws IOException {
        // In cima al menu, che sta nel layout: sulla home lo si e' provato come blocco e come riga, e tutte e due le volte
        // spingeva in basso le cifre di cui l'anello e' fatto.
        String layout = read(LAYOUT);
        int testataDelMenu = layout.indexOf("<div class=\"menu-head\"");
        int barra = layout.indexOf("~{fragments/ai-allowance :: counters}");
        int primaVoce = layout.indexOf("th:href=\"@{/dashboard}\"", testataDelMenu);
        assertThat(barra).as("the drawer draws it").isGreaterThan(0);
        assertThat(barra).isGreaterThan(testataDelMenu).isLessThan(primaVoce);
        // E lo script la fa rileggere quando il menu si apre: il menu non si ridisegna fra Home, Calendario e Chat.
        assertThat(read(Path.of("src/main/resources/static/js/app.js")))
                .contains("window.htmx.trigger(usage, 'drawer-opened')");
    }

    @Test
    @DisplayName("le frasi della barra ci sono nelle due lingue, e il «?» non dice un tetto")
    void theSentencesAreThere() throws IOException {
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            String testo = read(Path.of("src/main/resources/" + bundle));
            for (String key : new String[] {"ai.left.heading=", "ai.usage.week=", "ai.left.used=", "ai.left.body=",
                    "ai.usage.reset.TODAY=", "ai.usage.reset.TODAY_MINUTES=", "ai.usage.reset.SOON=",
                    "ai.usage.reset.WEEK=", "ai.usage.reset.MONTH=", "ai.usage.reset.RENEWS="}) {
                assertThat(testo).as(bundle + " " + key).contains("\n" + key);
            }
            String frase = testo.lines().filter(l -> l.startsWith("ai.left.body=")).findFirst().orElseThrow();
            assertThat(frase).as(bundle + ": il tetto di un piano non si dice").doesNotContain("{0}").doesNotContain("$");
        }
    }
}
