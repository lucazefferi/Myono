package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I segni in alto a destra di una testata ({@code .page-top-signs}) stanno fuori dal flusso, e si mettono rispetto
 * alla testata solo se questa porta {@code has-sign}: è lì che il foglio di stile la fa {@code position: relative}.
 * Senza, si mettono rispetto alla pagina, 24 punti più a destra: sulla voce delle analisi, che aveva solo
 * {@code has-two-signs}, il cestino stava sul bordo dello schermo (26/10, Luca: «ora il cestino è sul bordo»).
 */
class TheSignsSitInTheirHeaderTest {

    private static final Pattern HEADER = Pattern.compile("<header\\s+class=\"(page-top[^\"]*)\"[^>]*>(.*?)</header>",
            Pattern.DOTALL);

    @Test
    @DisplayName("una testata con i segni in alto a destra porta has-sign, o i segni escono dal bordo")
    void everyHeaderWithSignsHasTheSign() throws IOException {
        List<String> wrong = new ArrayList<>();
        int seen = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                Matcher header = HEADER.matcher(Files.readString(file));
                while (header.find()) {
                    if (!header.group(2).contains("page-top-signs")) {
                        continue;
                    }
                    seen++;
                    if (!List.of(header.group(1).split("\\s+")).contains("has-sign")) {
                        wrong.add(file + ": class=\"" + header.group(1) + "\"");
                    }
                }
            }
        }
        assertThat(seen).as("le testate con i segni: il profilo e la voce delle analisi").isGreaterThanOrEqualTo(2);
        assertThat(wrong).isEmpty();
    }
}
