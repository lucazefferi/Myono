package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La pagina resta al 100%.
 *
 * <p>Segnalato con la home ingrandita, l'anello tagliato a sinistra e mezza barra rapida fuori dallo
 * schermo: <i>"elimina possibilita' di zoomare la pagina, visualizzazione deve restare fisso al
 * 100%"</i>.
 *
 * <p>Tre cose, e la piu' importante non e' quella che sembra. Il meta viewport ferma il pizzico e il
 * doppio tocco dove viene rispettato; {@code touch-action: manipulation} toglie il doppio tocco anche
 * dove non lo e'. Ma lo zoom nella schermata non veniva da nessuno dei due: su iPhone, Safari
 * ingrandisce la pagina da solo quando si mette a fuoco un campo con il testo sotto i 16px, e
 * {@code user-scalable=no} lo ignora da iOS 10 in poi. I campi erano a 15px. Un pixel.
 *
 * <p>Le quattro pagine legali restano ingrandibili di proposito: sono documenti da leggere, non
 * l'interfaccia, e un'informativa che non si puo' ingrandire e' un problema di accessibilita' vero -
 * WCAG 1.4.4 chiede che il testo arrivi al 200%.
 */
class FixedZoomTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("l'applicazione e la vetrina dichiarano una scala fissa")
    void theViewportIsLocked() throws IOException {
        for (String page : new String[] {"layout.html", "landing.html"}) {
            assertThat(read(TEMPLATES.resolve(page)))
                    .as(page + " deve restare al 100%")
                    .contains("content=\"width=device-width, initial-scale=1,"
                            + " maximum-scale=1, user-scalable=no\"");
        }
    }

    @Test
    @DisplayName("i documenti legali restano ingrandibili")
    void theLegalPagesStayZoomable() throws IOException {
        for (String page : new String[] {"legal/privacy-policy-it.html", "legal/privacy-policy-en.html",
                "legal/terms-it.html", "legal/terms-en.html"}) {
            assertThat(read(TEMPLATES.resolve(page)))
                    .as(page + " e' un documento da leggere, non l'interfaccia")
                    .contains("content=\"width=device-width, initial-scale=1\"")
                    .doesNotContain("user-scalable=no");
        }
    }

    /**
     * La regola che vale su iPhone, dove il meta non conta.
     *
     * <p>Cercata su tutte le regole che nominano un campo, non solo su quella condivisa: un campo
     * qualsiasi rimesso a 15px riporta indietro esattamente lo stesso difetto, e lo riporta su una
     * schermata sola - quindi nessuno lo collega allo zoom.
     */
    @Test
    @DisplayName("nessun campo di testo scende sotto i 16px")
    void noFieldInvitesTheAutomaticZoom() throws IOException {
        // Senza commenti, o il selettore catturato si porta dietro il commento che lo precede: una
        // nota che nomina "input" faceva sembrare un campo la regola del bottone piccolo.
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher rules = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        List<String> tooSmall = new java.util.ArrayList<>();

        while (rules.find()) {
            String selector = rules.group(1);
            String body = rules.group(2);
            boolean aField = selector.contains("input")
                    || selector.contains("textarea")
                    || selector.contains("select");
            if (!aField || selector.contains("checkbox") || selector.contains("radio")
                    || selector.contains("[type=\"file\"]")) {
                continue;
            }
            Matcher size = Pattern.compile("font-size:\\s*(\\d+(?:\\.\\d+)?)px").matcher(body);
            while (size.find()) {
                if (Double.parseDouble(size.group(1)) < 16) {
                    tooSmall.add(selector.strip() + " -> " + size.group(1) + "px");
                }
            }
        }

        assertThat(tooSmall)
                .as("su iPhone un campo sotto i 16px ingrandisce la pagina appena viene toccato,"
                        + " e nessun meta viewport lo ferma")
                .isEmpty();
    }

    @Test
    @DisplayName("e il doppio tocco non ingrandisce nemmeno dove il meta viene ignorato")
    void doubleTapDoesNotZoom() throws IOException {
        assertThat(read(CSS)).contains("touch-action: manipulation;");
    }
}
