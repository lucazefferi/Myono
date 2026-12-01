package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Il monitor del cibo è scritto una volta</b>, e le due pagine che lo mostrano - la home e {@code /diet} -
 * includono quella (27/09: il monitor torna sulla home, <i>«No duplicates»</i>).
 *
 * <p>Un fatto del sorgente, quindi una prova sul sorgente: il markup del monitor (la testata, le barre, i
 * pasti, le righe dei sette giorni e degli obiettivi) sta solo in {@code fragments/nutrition-card.html}, e le due
 * pagine lo prendono con lo stesso {@code th:replace}. Che la resa sia la stessa lo dice
 * {@code TheHomeHoldsTheMonitorTest}, sulla pagina resa. E il controller del cibo risponde con quel contenitore
 * a tutte e due le pagine: la porta della home con la sua cifra, un secondo disegno della stessa testata, non c'è
 * più.
 */
class TheFoodMonitorIsWrittenOnceTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final String INCLUDE = "~{fragments/nutrition-card :: nutritionCard}";

    @Test
    @DisplayName("la home e /diet includono lo stesso frammento, e il markup del monitor non sta da nessun'altra parte")
    void oneFragment() throws IOException {
        for (String page : List.of("dashboard/index.html", "diet/index.html")) {
            assertThat(read(TEMPLATES.resolve(page))).as(page).contains(INCLUDE);
        }
        List<String> pieces = List.of("nutrition-head", "macro-rings", "nutrition-meals", "nutrition-more",
                "meal-row", "nutrition-kcal-value");
        try (Stream<Path> all = Files.walk(TEMPLATES)) {
            for (Path template : all.filter(file -> file.toString().endsWith(".html")).toList()) {
                if (template.endsWith(Path.of("fragments/nutrition-card.html"))) {
                    continue;
                }
                String markup = withoutComments(read(template));
                for (String piece : pieces) {
                    assertThat(Pattern.compile("class=\"[^\"]*\\b" + piece + "\\b").matcher(markup).find())
                            .as("%s disegna «%s» per conto suo", TEMPLATES.relativize(template), piece).isFalse();
                }
            }
        }
    }

    @Test
    @DisplayName("il controller del cibo risponde con il contenitore del monitor, sulla home come su /diet")
    void oneAnswer() throws IOException {
        String controller = read(Path.of("src/main/java/app/myono/controller/NutritionController.java"));
        assertThat(controller).contains("\"fragments/nutrition-card :: nutritionCard\"")
                .doesNotContain("nutrition-card :: door\"");
        assertThat(withoutComments(read(TEMPLATES.resolve("fragments/nutrition-card.html"))))
                .as("la riga della home non ridisegna la cifra della testata").doesNotContain("nutritionDoor");
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }
}
