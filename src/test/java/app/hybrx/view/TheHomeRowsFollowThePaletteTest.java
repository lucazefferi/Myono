package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le righe nuove della home si colorano con i gettoni, e con quelli che reggono le sette tavolozze.
 *
 * <p><b>Il difetto da cui nasce.</b> «Modifica» sulla riga di una gara era in {@code --accent-2}:
 * con la tavolozza volt quel colore è quasi bianco, e nel tema chiaro non si scurisce — una parola
 * bianca su una carta bianca, visto il 26/09 e presente anche su {@code main}. Lo stesso per «+ altre
 * N» ({@code .week-more-events > summary}). Luca, 26/09: <i>«ovviamente mantieni anche gli altri temi
 * colorati»</i>: ogni colore della grafica nuova è un gettone che segue la tavolozza e il tema, e per
 * il testo e i segni è {@code --accent-text}, che nel chiaro si scurisce.
 *
 * <p>È una proprietà del foglio di stile, quindi si legge il foglio: ogni regola il cui selettore
 * nomina una delle classi delle righe nuove, e nient'altro (la trappola dei controlli di assenza
 * scritta in {@code src/test/CLAUDE.md}: si restringe il testo alla cosa di cui si parla). Non vede
 * un colore che arriva da una regola generica: quello lo trova il controllo a occhio, con volt nel
 * tema chiaro.
 */
class TheHomeRowsFollowThePaletteTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CHECKIN = Path.of("src/main/resources/static/css/checkin.css");

    /** Le classi delle righe e dei segni nuovi della home (taglio 2), e la tendina che le raccoglie. */
    private static final List<String> NEW_ON_THE_HOME = List.of(
            ".event-row", ".record-ico", ".week-more-events", ".checkin-door", ".readiness-text");

    @Test
    @DisplayName("nessun testo o segno delle righe nuove in --accent-2, e nessun colore scritto a mano")
    void theRowsUseTokensThatFollowThePalette() throws IOException {
        List<String> rules = new ArrayList<>();
        rules.addAll(rulesNaming(read(CSS)));
        rules.addAll(rulesNaming(read(CHECKIN)));
        assertThat(rules).as("le regole delle righe nuove ci sono").isNotEmpty();

        for (String rule : rules) {
            assertThat(rule)
                    .as("un colore di testo o di segno che con volt nel chiaro sparisce: " + rule)
                    .doesNotContainPattern("(?<![-\\w])color:\\s*var\\(--accent-2\\)");
            assertThat(rule)
                    .as("un colore scritto a mano non segue ne' la tavolozza ne' il tema: " + rule)
                    .doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b")
                    .doesNotContainPattern("rgba?\\(");
        }
    }

    /** Il foglio senza commenti: un commento che cita il difetto non e' il difetto. */
    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Ogni regola (selettore e corpo) il cui selettore nomina una delle classi nuove. */
    private static List<String> rulesNaming(String css) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            String selector = rule.group(1);
            for (String name : NEW_ON_THE_HOME) {
                if (Pattern.compile(Pattern.quote(name) + "(?![-\\w])").matcher(selector).find()) {
                    found.add(selector.strip() + " {" + rule.group(2) + "}");
                    break;
                }
            }
        }
        return found;
    }
}
