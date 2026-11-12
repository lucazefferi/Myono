package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Due funzioni con lo stesso nome nello stesso pezzo di script: in JavaScript la seconda dichiarazione vince sulla prima, in
 * tutto il pezzo, senza un errore. Nella pillola del recupero c'erano due {@code orologio} - una scriveva «1:27», l'altra,
 * aggiunta il 09/10 per le ripetute, leggeva «1:30» -: la pillola contava «87» e a fine riposo scriveva «NaN VAI» (Luca,
 * 12/10, con la cattura). Un fatto del sorgente, e questa prova lo legge: ogni pezzo che si apre con {@code (function} a
 * capo, e le dichiarazioni allo stesso rientro.
 */
class NoScriptDeclaresAFunctionTwiceTest {

    private static final Pattern DECLARATION = Pattern.compile("^([ \\t]*)function\\s+(\\w+)\\s*\\(", Pattern.MULTILINE);

    /** I nomi dichiarati due volte allo stesso rientro, pezzo per pezzo. */
    static List<String> twice(String source) {
        List<String> found = new ArrayList<>();
        int piece = 0;
        for (String chunk : source.split("\\n(?=\\(function)")) {
            Map<String, Integer> seen = new HashMap<>();
            Matcher matcher = DECLARATION.matcher(chunk);
            while (matcher.find()) {
                String key = matcher.group(1).length() + ":" + matcher.group(2);
                if (seen.merge(key, 1, Integer::sum) == 2) {
                    found.add("pezzo " + piece + ": " + matcher.group(2));
                }
            }
            piece++;
        }
        return found;
    }

    @Test
    @DisplayName("nessuno script dichiara due funzioni con lo stesso nome nello stesso pezzo")
    void noFunctionIsDeclaredTwice() throws IOException {
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/static/js"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".js")).toList()) {
                assertThat(twice(Files.readString(file, StandardCharsets.UTF_8))).as(file.toString()).isEmpty();
            }
        }
    }

    @Test
    @DisplayName("la guardia vede il doppione della pillola, e lascia passare due nomi uguali in pezzi diversi")
    void theGuardSeesTheDouble() {
        String pill = "(function () {\n  function orologio(secondi) {\n  }\n  function orologio(testo) {\n  }\n})();\n";
        assertThat(twice(pill)).containsExactly("pezzo 0: orologio");
        String apart = "(function () {\n  function orologio(a) {}\n})();\n(function () {\n  function orologio(b) {}\n})();\n";
        assertThat(twice(apart)).isEmpty();
    }
}
