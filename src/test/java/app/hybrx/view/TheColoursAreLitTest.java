package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>I colori accesi, come nel mock</b> (Luca, 30/09: <i>«rendi i colori accesi come nel mock in tutta la palette dell'app, ora sono
 * troppo spenti e desaturi»</i>, cerchiando l'onda della carta del saluto). L'accento era gia' pieno - il rosa del numero misurato sul
 * telefono e' lo stesso delle caselle del mock - ma i colori che ne derivano no: l'onda era un grigio-blu (#3981b2) e un magenta scuro
 * (#7b1066), le calorie mescolate al fondo della carta. Qui: l'onda di ogni tavolozza e' fatta dei due colori veri della tavolozza, e le
 * calorie sono i due colori pieni. L'anello rinforzato si guarda (il colore relativo di oklch lo calcola il browser).
 */
class TheColoursAreLitTest {

    private static final Pattern DECLARED = Pattern.compile("principale (#[0-9a-f]{6}), dettaglio (#[0-9a-f]{6})");
    private static final Pattern STOP = Pattern.compile("stop-color=\"(#[0-9a-f]{6})\"");

    @Test
    @DisplayName("l'onda del saluto e' fatta dei colori pieni della sua tavolozza, senza grigi")
    void theWaveWearsThePalette() throws Exception {
        for (String palette : List.of("pink", "atomic", "chrome", "neon", "tiffany")) {
            String svg = Files.readString(Path.of("src/main/resources/static/img/home/saluto-onda-" + palette + "-accesa.svg"));
            Matcher declared = DECLARED.matcher(svg);
            assertThat(declared.find()).as(palette).isTrue();
            Matcher stop = STOP.matcher(svg);
            String[] stops = new String[4];
            for (int i = 0; i < 4; i++) {
                assertThat(stop.find()).as(palette + ": quattro fermate").isTrue();
                stops[i] = stop.group(1);
            }
            assertThat(stops[0]).as(palette + ": l'onda e' il dettaglio").isEqualTo(declared.group(2));
            assertThat(stops[1]).as(palette + ": l'onda e' il dettaglio").isEqualTo(declared.group(2));
            assertThat(stops[2]).as(palette + ": l'angolo parte dal principale").isEqualTo(declared.group(1));
        }
    }

    @Test
    @DisplayName("le calorie sono i due colori pieni, non mescolati al fondo")
    void theCaloriesArePure() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains("--kcal-active: var(--accent);").contains("--kcal-basal: var(--accent-2);")
                .doesNotContain("--kcal-active: color-mix");
    }
}
