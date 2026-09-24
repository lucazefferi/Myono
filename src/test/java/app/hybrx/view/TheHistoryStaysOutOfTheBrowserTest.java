package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * htmx non tiene copie delle pagine nel browser.
 *
 * <p><b>Scan S-121.</b> Prima di ogni {@code hx-push-url} (le settimane del programma) htmx salvava
 * il body intero della pagina in {@code localStorage}, fino a dieci pagine: nome, gara, settimane e
 * il token CSRF, rimasti dopo il logout e dopo la cancellazione dell'account. Il comportamento l'ha
 * misurato Chromium con htmx 2.0.4 e questa configurazione (215 byte con il nome dentro prima,
 * niente dopo, e il tasto Indietro che ricarica la pagina); qui resta la configurazione, che è un
 * fatto del sorgente. Il logout manda anche {@code Clear-Site-Data} ({@code WebSecurityIT}).
 */
class TheHistoryStaysOutOfTheBrowserTest {

    @Test
    @DisplayName("la cronologia di htmx non scrive pagine, e un Indietro ricarica")
    void htmxKeepsNoPages() throws Exception {
        String layout = Files.readString(Path.of("src/main/resources/templates/layout.html"));
        Matcher meta = Pattern.compile("<meta name=\"htmx-config\" content='([^']*)'>").matcher(layout);
        assertThat(meta.find()).as("la configurazione di htmx è nel layout").isTrue();

        JsonNode config = new ObjectMapper().readTree(meta.group(1));

        assertThat(config.path("historyCacheSize").asInt(-1)).isZero();
        assertThat(config.path("refreshOnHistoryMiss").asBoolean(false)).isTrue();
    }
}
