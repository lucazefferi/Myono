package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Le carte della home stanno tutte alla stessa distanza.</b>
 *
 * <p>29/09, con tre stacchi segnati in rosso: <i>«le schede devono avere una distanza standard le une
 * dalle altre, sempre uguale»</i>. Misurati in Chromium: 34 fra la sezione «Programma» e la prima carta
 * «In programma», 28 fra le due carte del giorno, 16 fra tutte le altre - mentre il passo dichiarato
 * della colonna era 18. Dopo la correzione, 18 dappertutto.
 *
 * <p>Letto sulle due regole e non chiesto alla cascata: sul {@code margin-top} c'e' una regola
 * {@code :where(.card h3 + ul, ...)} che {@link Cascade} non sa valutare, e che lei - giustamente -
 * rifiuta di saltare. La misura a schermo l'ha fatta il controllo col browser (skill controllo-ui).
 */
class TheHomeCardsKeepOneStepTest {

    private static final String STEP = "var(--passo-sezione)";

    private static String rule(String css, String selector) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)\\}").matcher(css);
        assertThat(m.find()).as("la regola %s", selector).isTrue();
        return m.group(1).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /**
     * Solo le carte della colonna: <i>«dentro le macroschede possiamo variare per ottimizzare gli
     * spazi»</i>. La variabile si riscrive sotto la colonna, e non si eredita dalla carta che contiene.
     */
    @Test
    @DisplayName("una carta della colonna sta al passo delle sezioni; una carta dentro una carta a 16, com'era")
    void aCardOfTheColumnTakesTheStep() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));

        assertThat(rule(css, ".card")).contains("margin-top: var(--passo-carta, 16px);");
        assertThat(rule(css, ":where(.app-shell > *)")).contains("--passo-carta: " + STEP + ";");
        assertThat(rule(css, ":where(.app-shell > * *)")).contains("--passo-carta: 16px;");
    }

    @Test
    @DisplayName("le carte di un giorno «In programma» stanno al passo, e la prima non ci somma il suo margine")
    void theCardsOfADayTakeTheStep() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));

        assertThat(rule(css, ".week-plan-toggle:checked + .week-plan-day")).contains("gap: " + STEP + ";");
        assertThat(rule(css, ".week-plan-day > .card")).contains("margin-top: 0;");
    }
}
