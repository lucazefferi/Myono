package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I rifiuti che si vedono (15/11, DA-FARE §96): le frasi che app.js scrive quando una richiesta htmx prende un 429 o un
 * 503 stanno nella testata del layout, nelle due lingue, e lo script le cerca con i nomi giusti.
 *
 * <p>Qui i fatti del sorgente: i nomi delle righe, le chiavi e il segnaposto dei secondi. Il comportamento - la frase nel
 * tracker, le tre ripartenze e «Riprova», il riquadro del coach, il modulo che tiene il testo - si è provato nel browser,
 * con htmx e app.js veri e un server che risponde 429, rosso senza il modulo e verde con (DECISIONI 2026-11-15 (2)).
 */
class TheBusyRefusalsAreSaidTest {

    private static final List<String> NAMES = List.of("save", "save-stop", "coach", "form", "retry");

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static Properties bundle(String path) throws IOException {
        Properties properties = new Properties();
        properties.load(new StringReader(read(path)));
        return properties;
    }

    @Test
    @DisplayName("ogni frase ha la sua riga nella testata, la sua chiave nelle due lingue, e lo script la cerca")
    void everySentenceIsInTheHeadAndReadByTheScript() throws IOException {
        String layout = read("src/main/resources/templates/layout.html");
        String script = read("src/main/resources/static/js/app.js");
        Properties italian = bundle("src/main/resources/messages_it.properties");
        Properties english = bundle("src/main/resources/messages.properties");
        for (String name : NAMES) {
            String key = "busy." + name.replace('-', '.');
            assertThat(layout).contains("<meta name=\"myono-busy-" + name + "\" th:content=\"#{" + key + "}\">");
            assertThat(italian.getProperty(key)).as(key + " in italiano").isNotBlank();
            assertThat(english.getProperty(key)).as(key + " in inglese").isNotBlank();
            assertThat(script).as("app.js la legge").contains("frase('" + name + "')");
        }
        assertThat(script).contains("'meta[name=\"myono-busy-' + nome + '\"]'");
    }

    @Test
    @DisplayName("la frase del tracker ha il segnaposto dei secondi che lo script sostituisce, nelle due lingue")
    void theTrackerSentenceSaysTheSeconds() throws IOException {
        assertThat(bundle("src/main/resources/messages_it.properties").getProperty("busy.save")).contains("%S%");
        assertThat(bundle("src/main/resources/messages.properties").getProperty("busy.save")).contains("%S%");
        assertThat(read("src/main/resources/static/js/app.js")).contains("frase('save').replace('%S%', String(secondi))");
    }

    @Test
    @DisplayName("lo script risponde al 429 e al 503, e riparte da solo tre volte (Luca, 15/11)")
    void theScriptAnswersTheTwoStatuses() throws IOException {
        String script = read("src/main/resources/static/js/app.js");
        assertThat(script).contains("var OCCUPATO = [429, 503];").contains("var TENTATIVI = 3;");
    }
}
