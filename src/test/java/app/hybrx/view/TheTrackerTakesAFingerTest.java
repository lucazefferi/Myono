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
 * Il tracker si usa sudati, con il telefono sul rack: i bersagli e i segni del ridisegno (taglio 4b,
 * 26/09), letti nel foglio di stile perché sono fatti del foglio. Le misure vere le ha prese il dito
 * nel browser, a 360 e 390 (DECISIONI 2026-09-26 (6)); qui si tiene quello che, tolto, le rompe.
 *
 * <ul>
 *   <li><b>La spunta è alta come le scatole accanto</b>: la faccia 52 e il fianco della tessera 4,
 *       cioè i 56 della scatola. Era 44 in una fila di scatole da 56. E premuta tiene il fianco:
 *       toglierlo la faceva affondare di quattro punti sotto il dito, e i bottoni qui non si muovono
 *       alla pressione ({@code src/main/resources/CLAUDE.md}).</li>
 *   <li><b>«+30s» e «Salta»</b> prendono 44 punti con uno pseudo-elemento trasparente, e restano
 *       disegnati a 36: la pillola non cresce.</li>
 *   <li><b>Un carico lungo sta intero nella scatola a 360</b> (P13): «102,5» e «61,25» misuravano 53
 *       punti in uno spazio di 50, e uscivano «102.».</li>
 *   <li><b>I segni si leggono con volt nel chiaro</b>: l'anello del recupero, il bordo della pillola
 *       a recupero finito, il fuoco da tastiera, il fondo della serie fatta, il filo della carta fatta,
 *       il segno del coach, la barra e il punto della testata sono in {@code --accent-text}, che nel
 *       chiaro si scurisce. Con {@code --accent} erano giallo chiaro su bianco (critica della pagina,
 *       E8). Il pieno della spunta premuta resta {@code --accent}: è un pieno, non un segno.</li>
 * </ul>
 * Ogni controllo guarda <b>tutte</b> le regole che nominano la classe, anche quelle scritte dopo o
 * dentro a un {@code @media}: una regola più in giù che rimette la spunta a 44 è la stessa perdita.
 */
class TheTrackerTakesAFingerTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Ogni regola il cui selettore soddisfa il pattern, intera: selettore e corpo. */
    private static List<String> rules(String sheet, String selectorPattern) {
        List<String> out = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(sheet);
        Pattern selector = Pattern.compile(selectorPattern);
        while (rule.find()) {
            if (selector.matcher(rule.group(1)).find()) {
                out.add(rule.group(1).strip() + " {" + rule.group(2) + "}");
            }
        }
        return out;
    }

    private static final String TICK = "\\.plan-tick(?![\\w-])";

    @Test
    @DisplayName("la spunta e' alta come le scatole: faccia 52 e fianco 4, e nessuna regola la riabbassa")
    void theTickIsAsTallAsTheBoxes() throws IOException {
        String sheet = css();
        List<String> tick = rules(sheet, TICK);
        assertThat(tick).anyMatch(r -> r.contains("height: 52px") && r.contains("align-self: start"));
        for (String rule : tick) {
            Matcher height = Pattern.compile("(?<![\\w-])(?:min-)?height:\\s*(\\d+)px").matcher(rule);
            while (height.find()) {
                assertThat(Integer.parseInt(height.group(1))).as(rule).isGreaterThanOrEqualTo(52);
            }
        }
        assertThat(rules(sheet, "\\.session-grid-kg(?![\\w-])"))
                .as("la colonna della spunta resta 44: le scatole non si stringono")
                .anyMatch(r -> r.contains("grid-template-columns: 22px repeat(3, minmax(0, 1fr)) 44px"));
        assertThat(rules(sheet, "^\\s*input\\.session-box\\s*$"))
                .anyMatch(r -> r.contains("height: 56px"));
    }

    @Test
    @DisplayName("la spunta premuta tiene il fianco della tessera: non affonda sotto il dito")
    void aPressedTickDoesNotSink() throws IOException {
        List<String> pressed = rules(css(), TICK + "\\[aria-pressed=\"true\"\\]\\s*$");
        assertThat(pressed).isNotEmpty();
        for (String rule : pressed) {
            if (rule.contains("box-shadow")) {
                assertThat(rule).as(rule).contains("var(--lift-edge)");
            }
        }
        assertThat(pressed).anyMatch(r -> r.contains("--solid: var(--accent)"));
    }

    @Test
    @DisplayName("«+30s» e «Salta»: bersaglio da 44, disegno a 36, la pillola non cresce")
    void theRestCommandsTakeAFinger() throws IOException {
        String sheet = css();
        List<String> buttons = rules(sheet, "\\.rest-timer \\.btn\\s*$");
        assertThat(buttons).anyMatch(r -> r.contains("min-height: 36px") && r.contains("position: relative"));
        for (String rule : rules(sheet, "\\.rest-timer(?![\\w-])[^,{]*\\.btn(?![\\w-])")) {
            assertThat(rule).as(rule).doesNotContainPattern("(?<![\\w-])(?:min-)?height:\\s*(?:3[7-9]|[4-9]\\d)px");
        }
        List<String> target = rules(sheet, "\\.rest-timer \\.btn::after");
        assertThat(target).anyMatch(r -> r.contains("position: absolute") && r.contains("inset: -4px 0"));
    }

    @Test
    @DisplayName("i comandi piccoli del tracker prendono 44 punti")
    void theSmallCommandsTakeAFinger() throws IOException {
        String sheet = css();
        assertThat(rules(sheet, "\\.btn-sm::after")).anyMatch(r -> r.contains("inset: -2px 0"));
        assertThat(rules(sheet, "^\\s*\\.btn-sm\\s*$")).anyMatch(r -> r.contains("min-height: 40px")
                && r.contains("position: relative"));
    }

    @Test
    @DisplayName("a 360 la scatola lascia al carico lo spazio di «102,5»")
    void aLongLoadFitsTheBox() throws IOException {
        String sheet = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher narrow = Pattern.compile("@media \\(max-width: 379px\\) \\{((?:[^{}]*\\{[^{}]*\\})*)[^{}]*\\}")
                .matcher(sheet);
        boolean found = false;
        while (narrow.find()) {
            if (narrow.group(1).contains("input.session-box") && narrow.group(1).contains("padding-inline: 2px")) {
                found = true;
            }
        }
        assertThat(found).as("sotto i 380 l'imbottitura laterale della scatola scende a 2").isTrue();
    }

    /**
     * I segni del tracker in {@code --accent-text}: nessun {@code var(--accent)} nudo nelle regole che
     * li disegnano. Il pieno della spunta premuta ({@code background}) è l'eccezione, detta qui.
     */
    @Test
    @DisplayName("i segni del tracker si leggono con volt nel chiaro")
    void theSignsReadInTheLight() throws IOException {
        String sheet = css();
        List<String> signs = new ArrayList<>();
        for (String selector : List.of("\\.rest-timer-ring\\s*$", "\\.rest-timer\\.is-done\\s*$",
                TICK + ":focus-visible", "\\.session-exercise > summary:focus-visible",
                "\\.session-cell\\.is-done", "\\.session-exercise\\.is-done::after", "\\.coach-raise-badge\\s*$",
                "\\.coach-raise-plus", "\\.session-top \\.session-meter", "\\.session-top \\.session-live")) {
            List<String> found = rules(sheet, selector);
            assertThat(found).as(selector).isNotEmpty();
            signs.addAll(found);
        }
        Pattern bare = Pattern.compile("(?<![-\\w])var\\(--accent\\)");
        for (String rule : signs) {
            assertThat(bare.matcher(rule).find()).as("un segno giallo chiaro su bianco: " + rule).isFalse();
        }
        for (String rule : rules(sheet, TICK + "\\[aria-pressed=\"true\"\\]\\s*$")) {
            String withoutFill = rule.replaceAll("background:\\s*var\\(--accent\\);", "")
                    .replaceAll("--solid:\\s*var\\(--accent\\);", "");
            assertThat(bare.matcher(withoutFill).find()).as("il bordo della spunta premuta: " + rule).isFalse();
        }
    }
}
