package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il carattere dell'interfaccia ha due pesi, 400 e 500, e le regole non ne chiedono altri. Il secondo era 600 fino al 31/10
 * (Luca: «Titoli mettili a 500 anziché 600», con il grassetto rimasto solo ai titoli: NothingIsBoldButTitlesTest).
 *
 * <p>Luca, 28/10: <i>«togli solo il grosso dei grassettati, massimo due pesi per font»</i>. Jost aveva cinque file
 * e le regole chiedevano sette pesi (400, 500, 600, 650, 700, 750, 800): un 800 senza il suo file usciva 800 lo
 * stesso, e un 650 cadeva sul file piu' vicino. Fuori dal conto la cartolina da condividere, che ha caratteri suoi
 * (Poppins, Inter Tight, Knewave, Kanit) e le sue regole {@code .story-font-*}; e dal 19/12 la sua carta nera nel feed
 * ({@code .post-card}, in Inter Tight, che ha i file 500 e 800).
 */
class TwoWeightsPerFontTest {

    private static final List<Path> SHEETS = List.of(
            Path.of("src/main/resources/static/css/app.css"),
            Path.of("src/main/resources/static/css/checkin.css"),
            Path.of("src/main/resources/static/css/footer.css"),
            Path.of("src/main/resources/static/css/health-sync.css"),
            Path.of("src/main/resources/static/css/landing.css"),
            Path.of("src/main/resources/static/css/live.css"),
            Path.of("src/main/resources/static/css/year-recap.css"));

    private static final Pattern FACE = Pattern.compile("@font-face\\s*\\{([^}]*)\\}");
    private static final Pattern RULE = Pattern.compile("([^{}]*)\\{([^{}]*)\\}");
    private static final Pattern WEIGHT = Pattern.compile("font-weight:\\s*(\\d+)");

    @Test
    @DisplayName("Jost ha due file, il 400 e il 500")
    void jostHasTwoFaces() throws IOException {
        String css = sheet(SHEETS.get(0));
        Set<String> weights = new TreeSet<>();
        Matcher face = FACE.matcher(css);
        while (face.find()) {
            if (face.group(1).contains("'Jost'")) {
                Matcher w = WEIGHT.matcher(face.group(1));
                assertThat(w.find()).isTrue();
                weights.add(w.group(1));
            }
        }
        assertThat(weights).containsExactly("400", "500");
    }

    @Test
    @DisplayName("nessuna regola dell'interfaccia chiede un peso che non sia 400 o 500")
    void everyRuleUsesOneOfTheTwo() throws IOException {
        Set<String> asked = new TreeSet<>();
        for (Path path : SHEETS) {
            String css = FACE.matcher(sheet(path)).replaceAll("");
            Matcher rule = RULE.matcher(css);
            while (rule.find()) {
                if (rule.group(1).contains(".story-font-") || rule.group(1).contains(".post-card")) {
                    continue;
                }
                Matcher w = WEIGHT.matcher(rule.group(2));
                while (w.find()) {
                    asked.add(w.group(1));
                }
            }
        }
        assertThat(asked).containsExactly("400", "500");
    }

    private static String sheet(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
