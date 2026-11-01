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
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una voce di una tendina si toglie, non si nasconde (01/11). Luca, con la cattura del foglio «Allenamento» di una seduta di
 * palestra su iPhone: <i>«per la palestra non esiste che vedo le schede anche delle ripetute»</i>. Lo script nascondeva le
 * schede delle altre discipline con {@code hidden} sulle voci: Chromium le toglie dalla lista, Safari su iPhone le mostra lo
 * stesso nella sua. Il comportamento si è visto nel browser (la tendina della palestra con le sole schede di palestra, e la
 * stessa con il codice di prima che teneva corsa e Hyrox); qui si tiene fuori la forma che lo rompe, in ogni script.
 */
class AnOptionIsTakenOutNotHiddenTest {

    /** Una scelta di voci di una tendina, e un {@code .hidden =} poco dopo: la forma che Safari ignora. */
    static final Pattern HIDDEN_OPTION = Pattern.compile(
            "querySelectorAll\\([^)]*option[^)]*\\)\\.forEach\\(function \\((\\w+)\\)[^}]{0,300}?\\1\\.hidden\\s*=");

    @Test
    @DisplayName("nessuno script nasconde una voce di una tendina con hidden: la toglie")
    void noScriptHidesAnOption() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> scripts = Files.walk(Path.of("src/main/resources/static/js"))) {
            for (Path script : scripts.filter(path -> path.toString().endsWith(".js")).toList()) {
                Matcher matcher = HIDDEN_OPTION.matcher(Files.readString(script, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    found.add(script.getFileName() + ": " + matcher.group().replaceAll("\\s+", " "));
                }
            }
        }
        assertThat(found).as("Safari su iPhone mostra una voce hidden: si toglie dalla tendina e si tiene da parte")
                .isEmpty();
    }

    @Test
    @DisplayName("la guardia vede la forma di prima, e lascia passare quella nuova")
    void theGuardSeesTheShape() {
        assertThat(HIDDEN_OPTION.matcher("modulo.querySelectorAll('select[name=\"planId\"] option[data-sport]')"
                + ".forEach(function (voce) {\n var sua = voce.getAttribute('data-sport') === sport;\n voce.hidden = !sua;")
                .find()).isTrue();
        assertThat(HIDDEN_OPTION.matcher("tendina.hybrxSchede = Array.prototype.slice.call(tendina.querySelectorAll("
                + "'option[data-sport]'));\n var scelta = tendina.value;").find()).isFalse();
    }
}
