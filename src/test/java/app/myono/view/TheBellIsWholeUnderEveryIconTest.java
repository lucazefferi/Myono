package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La campana della barra in basso è identica sotto ogni icona, la Home compresa.
 *
 * <p>Davide, 06/10, con la cattura della home: <i>«la campana sulla home è asimmetrica (lato sx poi chiuso), falla
 * IDENTICA alla campana sulle altre schede della barra»</i>. La Home stava a 47,8 punti dal bordo della barra, la
 * campana ne voleva 42 per lato più i 18 della curva dell'angolo, e lo script accorciava il lato sinistro: 29,8 contro
 * 42 a 390, 26,8 contro 39 a 360 (misurato in Chromium con la barra vera).
 *
 * <p>Due metà, in due file, e questa prova le tiene insieme. Lo script misura la campana una volta, uguale per tutte le
 * icone, e non più larga di quanto lasciano le icone agli estremi: è la garanzia che sia identica. Il foglio di stile dà
 * a quelle icone lo spazio per la campana intera: è la garanzia che sia larga come sotto il Calendario. Il conto si fa
 * con i numeri dei due file, alle larghezze dei telefoni; la forma della campana si guarda nel browser.
 */
class TheBellIsWholeUnderEveryIconTest {

    private static final Path STYLES = Path.of("src/main/resources/static/css/app.css");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    /** Le larghezze dei telefoni, dal più piccolo che la casa misura (360) a uno largo, dove la barra si ferma a 460. */
    private static final int[] PHONES = {360, 375, 390, 393, 412, 430, 768};

    @Test
    @DisplayName("lo script dà a tutte le icone la stessa campana, mai più larga dello spazio agli estremi")
    void theScriptMeasuresOneBellForAll() throws IOException {
        String script = withoutComments(Files.readString(SCRIPT, StandardCharsets.UTF_8));

        assertThat(script)
                .as("la larghezza del posto nella fila: se cambia, cambia anche il conto qui sotto")
                .contains("Math.min(100, (m.w - 36) / icone.length + 22)")
                .as("e non più dello spazio fra l'icona e la curva dell'angolo, da tutte e due le parti")
                .contains("larga = Math.min(larga, 2 * (c - RAGGIO), 2 * (m.w - RAGGIO - c));")
                .as("misurata per disposizione, non a ogni fotogramma")
                .contains("misuraCampana();\n  var arrivo = bersaglio();");
        assertThat(script).contains("var RAGGIO = 18;");
    }

    @Test
    @DisplayName("il foglio di stile lascia alle icone agli estremi lo spazio per la campana intera")
    void theOuterIconsHaveRoomForTheWholeBell() throws IOException {
        String css = withoutComments(Files.readString(STYLES, StandardCharsets.UTF_8));
        String bar = rule(css, ".bottom-bar");
        double side = px(bar, "padding:\\s*\\d+px\\s+(\\d+(?:\\.\\d+)?)px");
        double inset = px(bar, "width:\\s*calc\\(100%\\s*-\\s*(\\d+)px\\)");
        double max = px(bar, "max-width:\\s*(\\d+)px");
        assertThat(bar).contains("justify-content: space-around");
        double icon = px(rule(css, ".bar-icon"), "width:\\s*(\\d+)px");
        double mic = px(rule(css, ".mic-fab"), "width:\\s*(\\d+)px");
        double radius = 18;

        for (int phone : PHONES) {
            double w = Math.min(phone - inset, max);
            double free = w - 2 * side - (4 * icon + mic);
            assertThat(free).as("a %d punti le cinque icone stanno nella barra", phone).isGreaterThanOrEqualTo(0);
            double home = side + free / 5 / 2 + icon / 2;
            double half = Math.min(100, (w - 36) / 5 + 22) / 2;
            assertThat(home - radius)
                    .as("a %d punti, la metà della campana verso l'angolo sotto la Home (%.1f) è intera (%.1f)",
                            phone, home - radius, half)
                    .isGreaterThanOrEqualTo(half - 0.01);
        }
    }

    /** The first rule whose selector is exactly this, comments already gone. */
    private static String rule(String css, String selector) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)\\}").matcher(css);
        assertThat(m.find()).as("la regola %s", selector).isTrue();
        return m.group(1);
    }

    private static double px(String block, String regex) {
        Matcher m = Pattern.compile(regex).matcher(block);
        assertThat(m.find()).as(regex).isTrue();
        return Double.parseDouble(m.group(1));
    }

    private static String withoutComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
