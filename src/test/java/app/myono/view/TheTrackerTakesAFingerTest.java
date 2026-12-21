package app.myono.view;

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
 *   <li><b>La spunta è alta come le scatole accanto</b>: la faccia 52 e il fianco del bottone 4,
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
        // 52 piu' il fianco dei bottoni, da quattro («Bottoni principali 4px spessore», 27/09; per
        // qualche ora e' stato da sei, e la spunta 50): la spunta resta alta 56 come la scatola
        // accanto, fianco compreso.
        assertThat(tick).anyMatch(r -> r.contains("height: 52px") && r.contains("align-self: start"));
        // The rows of the workout are pills since 21/12 (the mock B): boxes of 48 and a round tick as tall as them.
        String pill = ".session-exercise .session-grid-kg:not(.session-grid-sides) > .plan-tick {";
        assertThat(tick).anyMatch(r -> r.startsWith(pill) && r.contains("height: 48px"));
        assertThat(sheet).contains(".session-exercise .session-grid-kg:not(.session-grid-sides) input.session-box { height: 48px;");
        for (String rule : tick) {
            if (rule.startsWith(pill)) {
                continue;
            }
            // Ogni grafia dell'altezza: max-height e block-size la riabbassavano in silenzio (verifica
            // delle prove, V22: «max-height: 44px» era verde).
            Matcher height = Pattern.compile("(?<![\\w-])(?:min-|max-)?(?:height|block-size):\\s*(\\d+)px")
                    .matcher(rule);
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
        // La faccia e le ombre le disegna la regola di tutti i bottoni, anche in :active: qui solo il
        // valore che legge. Riscritte qui erano una seconda copia (verifica delle regole, B3).
        assertThat(pressed).noneMatch(r -> r.matches("(?s).*[{;]\\s*(?:background|box-shadow)\\s*:.*"));
        // Nel colore di dettaglio dal 19/10 (ADoneSetWearsTheDetailColourTest), e senza alone dal 28/10 (NoGlowTest).
        assertThat(pressed).anyMatch(r -> r.contains("--solid: var(--accent-2)") && !r.contains("--button-extra"));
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
        assertThat(target).anyMatch(r -> r.contains("position: absolute")
                && reach(r, 36) >= 44);
    }

    /**
     * Quanto prende il dito con lo pseudo-elemento, per un bottone disegnato alto {@code drawn}: lo
     * pseudo-elemento si misura dal bordo INTERNO, e un bottone col filo da 1 ne perde uno per lato.
     * Misurato col dito il 26/09 (verifica browser D5): «+30s», «Togli per oggi», «Non carica le
     * gambe», «Tieni il precedente» prendevano 42, i pieni accanto 44. Il conto e' per il bottone con
     * il filo, il caso peggiore.
     */
    private static int reach(String rule, int drawn) {
        Matcher inset = Pattern.compile("inset:\\s*-(\\d+)px\\s+0").matcher(rule);
        return inset.find() ? drawn - 2 + 2 * Integer.parseInt(inset.group(1)) : 0;
    }

    @Test
    @DisplayName("i comandi piccoli del tracker prendono 44 punti")
    void theSmallCommandsTakeAFinger() throws IOException {
        String sheet = css();
        assertThat(rules(sheet, "\\.btn-sm::after")).anyMatch(r -> r.contains("position: absolute")
                && reach(r, 40) >= 44);
        assertThat(rules(sheet, "^\\s*\\.btn-sm\\s*$")).anyMatch(r -> r.contains("min-height: 40px")
                && r.contains("position: relative"));
    }

    /**
     * Senza script il redirect di una spunta porta all'ancora della carta, e la carta arrivava col
     * bordo alto sotto la testata fissa (verifica browser, 26/09, D2): lo scarto della barra, come le
     * carte del costruttore. E la nota della seduta, dove torna il suo salva.
     */
    @Test
    @DisplayName("la carta del tracker e la nota della seduta arrivano sotto la testata, non dietro")
    void theAnchorsLandUnderTheBar() throws IOException {
        List<String> margins = rules(css(), "(?<![\\w-])\\.session-exercise(?![\\w-])\\s*(?:,|$)");
        assertThat(margins).anyMatch(r -> r.contains("#session-note") && r.contains("scroll-margin-top: 90px"));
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
        // E nessuna regola piu' pesante, fuori da li', la rimette a 6: vince quella, a ogni larghezza
        // (verifica delle prove, V26: una regola piu' specifica fuori dal @media era verde).
        String outside = narrow.reset().replaceAll("");
        for (String rule : rules(outside, "session-box")) {
            if (!rule.matches("(?s).*[{;]\\s*padding(?:-inline|-left|-right)?\\s*:.*")) {
                continue;
            }
            String selector = rule.substring(0, rule.indexOf('{')).strip();
            for (String one : selector.split(",")) {
                if (one.contains("session-box")) {
                    assertThat(specificity(one)).as("piu' leggera di input.session-box sotto i 380: " + one)
                            .isLessThanOrEqualTo(specificity("input.session-box"));
                }
            }
        }
    }

    /** Il peso di un selettore, come un numero da confrontare: id, classi e attributi, elementi. */
    static int specificity(String selector) {
        String s = selector.replaceAll("::[\\w-]+", " x");
        int ids = s.split("#", -1).length - 1;
        int classes = s.split("\\.|\\[|:(?!:)", -1).length - 1;
        Matcher element = Pattern.compile("(?:^|[\\s>+~])([a-z][\\w-]*)").matcher(s);
        int elements = 0;
        while (element.find()) {
            elements++;
        }
        return ids * 10000 + classes * 100 + elements;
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
            // A set done is filled with the accent and written in --on-accent (21/12, the mock B): a fill, like the
            // pressed tick below, not a sign drawn in the accent.
            String sign = rule.contains("color: var(--on-accent)")
                    ? rule.replaceAll("background:\\s*var\\(--accent\\);", "") : rule;
            assertThat(bare.matcher(sign).find()).as("un segno giallo chiaro su bianco: " + rule).isFalse();
        }
        for (String rule : rules(sheet, TICK + "\\[aria-pressed=\"true\"\\]\\s*$")) {
            String withoutFill = rule.replaceAll("background:\\s*var\\(--accent\\);", "")
                    .replaceAll("--solid:\\s*var\\(--accent\\);", "");
            assertThat(bare.matcher(withoutFill).find()).as("il bordo della spunta premuta: " + rule).isFalse();
        }
    }
}
