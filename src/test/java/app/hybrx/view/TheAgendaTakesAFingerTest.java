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
 * <b>I comandi piccoli dell'agenda prendono un dito da 44 punti, senza cambiare il disegno.</b>
 *
 * <p>La lezione del taglio 2 (verifiche del 26/09, misurate con {@code elementFromPoint}): le frecce
 * della settimana erano 32×32, il {@code +} di un giorno 26×26, la X delle righe 34×30. Il disegno
 * resta quello — un margine negativo o un figlio trasparente allargano il bersaglio e lasciano
 * l'ingombro com'era, così a 360 punti la pastiglia «Settimana prossima» non torna a capo. Il numero
 * vero lo misura il controllo a occhio; qui si tengono le dichiarazioni che lo fanno vero, perché una
 * regola spostata o sovrascritta non va rossa da nessuna parte.
 *
 * <p>Il cerchio di una seduta resta 30×30 di proposito (decisioni del 26/09): è la presa del
 * trascinamento e porta {@code touch-action: none}, e un bersaglio più grande allargherebbe la zona in
 * cui la pagina non scorre — l'allargamento che il commento di {@code .agenda-disc} ha già rifiutato.
 */
class TheAgendaTakesAFingerTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("le frecce della settimana e del mese: 44 di bersaglio, 32 di ingombro")
    void theArrowsAreFingerSized() throws IOException {
        String arrows = body(read(), ".agenda-week-nav .week-nav,\n.agenda-month-nav .week-nav");
        assertThat(arrows).contains("width: 44px").contains("height: 44px").contains("margin: -6px");
    }

    @Test
    @DisplayName("il + di un giorno: il suo segno resta 26, un figlio trasparente lo porta a 44")
    void thePlusIsFingerSized() throws IOException {
        String css = read();
        assertThat(body(css, ".agenda-add > span")).contains("position: absolute").contains("inset: -9px");
        assertThat(body(css, ".agenda-add")).contains("width: 26px").contains("height: 26px");
    }

    @Test
    @DisplayName("le righe dell'agenda: il margine sul collegamento, e la X da 44")
    void theRowsTakeAFinger() throws IOException {
        String css = read();
        assertThat(selectorOf(css, "padding: 0; gap: 0;")).contains(".record-tile.agenda-row");
        assertThat(selectorOf(css, "margin: -7px -6px;")).contains(".record-tile.agenda-row > .record-erase .orb-x");
    }

    /**
     * <b>Una regola scritta dopo, più specifica, rimetteva le frecce a 32 e il + a 26</b>, e la prova
     * che legge la regola col selettore esatto restava verde (verifica delle prove, 26/09). Qui ogni
     * regola il cui ultimo pezzo del selettore è la freccia, il {@code +} o il suo figlio: solo la
     * regola che fa il bersaglio può dirne la misura.
     */
    @Test
    @DisplayName("nessun'altra regola rimette la misura delle frecce e del +")
    void noOtherRuleTakesTheSizeBack() throws IOException {
        String css = read();
        assertThat(sizing(css, "\\.week-nav(?:\\.[\\w-]+|:[\\w-]+)*",
                        "(?:^|[\\s>])\\.agenda-(?:week|month)-nav\\b"))
                .as("le frecce dell'agenda")
                .containsExactly(".agenda-week-nav .week-nav,\n.agenda-month-nav .week-nav");
        assertThat(sizing(css, "\\.agenda-add(?:\\.[\\w-]+|:[\\w-]+)*\\s*>\\s*span", ""))
                .as("il figlio che porta il bersaglio del +")
                .containsExactly(".agenda-add > span");
        assertThat(sizing(css, "\\.agenda-add(?:\\.[\\w-]+|:[\\w-]+)*", ""))
                .as("il segno del +: la regola di tutti i + e quella dell'agenda")
                .containsExactlyInAnyOrder(".agenda-add");
    }

    /** La guardia qui sopra prova anche se stessa: le due regole che la verifica aveva scritto. */
    @Test
    @DisplayName("la guardia vede una regola più specifica scritta dopo")
    void theGuardSeesALaterRule() {
        String sheet = String.join("\n",
                ".agenda-week-nav .week-nav,\n.agenda-month-nav .week-nav { width: 44px; height: 44px; margin: -6px; }",
                ".agenda-week-nav a.week-nav { width: 32px; height: 32px; margin: 0; }",
                ".week-nav.is-spent { opacity: .28; }",
                ".agenda-add > span { position: absolute; inset: -9px; }",
                ".agenda-day .agenda-add > span { inset: 0; }");
        assertThat(sizing(sheet, "\\.week-nav(?:\\.[\\w-]+|:[\\w-]+)*",
                        "(?:^|[\\s>])\\.agenda-(?:week|month)-nav\\b"))
                .hasSize(2);
        assertThat(sizing(sheet, "\\.agenda-add(?:\\.[\\w-]+|:[\\w-]+)*\\s*>\\s*span", ""))
                .hasSize(2);
    }

    @Test
    @DisplayName("«Modifica» nel pannello è alto 44, e il suo Salva non sta attaccato alla nota")
    void theChangeFoldTakesAFinger() throws IOException {
        String css = read();
        String summary = body(css, ".agenda-panel-controls > .planned-edit > summary");
        assertThat(summary)
                .as("era 244×19: largo, ma alto una riga di testo")
                .contains("min-height: 44px");
        assertThat(body(css, ".agenda-panel-controls .planned-edit form > .btn"))
                .as("il campo Nota finiva a y=1750 e il Salva cominciava a y=1750")
                .containsPattern("margin-top: 1[2-9]px");
    }

    /**
     * «Sposta, salta ed elimina sulla stessa riga» è una proprietà del disegno, e la misura vera è
     * nel browser (lo stesso {@code offsetTop} per i tre). Qui la lista delle regole che toccano la
     * fila, scritta per intero: una regola nuova che manda «Elimina» a capo è una regola in più.
     */
    @Test
    @DisplayName("la fila dei tre comandi ha le sue regole, e nessun'altra")
    void theRowOfThreeHasItsRulesOnly() throws IOException {
        List<String> selectors = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(read());
        while (rule.find()) {
            if (rule.group(1).contains(".agenda-panel-controls")) {
                selectors.add(rule.group(1).strip().replaceAll("\\s+", " "));
            }
        }
        assertThat(selectors).containsExactlyInAnyOrder(
                ".agenda-panel-controls",
                ".agenda-panel-controls > .planned-actions",
                ".agenda-panel-controls > form, .agenda-panel-controls > a.btn, .agenda-panel-controls > .planned-actions > form",
                ".agenda-panel-controls .btn",
                ".agenda-panel-controls > .planned-edit",
                ".agenda-panel-controls > .planned-edit > summary",
                ".agenda-panel-controls .planned-edit form > .btn");
    }

    /**
     * I selettori delle regole il cui ultimo pezzo è {@code last} (e, se {@code context} non è
     * vuoto, che nominano anche il contenitore) e che dichiarano una misura.
     */
    private static List<String> sizing(String css, String last, String context) {
        List<String> found = new ArrayList<>();
        // Con o senza il nome dell'elemento davanti: a.week-nav è la stessa freccia, più specifica.
        Pattern ends = Pattern.compile("(?:^|[\\s>+~])[\\w-]*" + last + "$");
        Pattern inside = context.isEmpty() ? null : Pattern.compile(context);
        Pattern size = Pattern.compile("(?:^|[;\\s])(?:width|height|min-width|min-height|margin|inset|flex)\\s*:");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            String selector = rule.group(1).strip();
            boolean mine = false;
            for (String one : selector.split(",")) {
                String strip = one.strip();
                if (ends.matcher(strip).find() && (inside == null || inside.matcher(strip).find())) {
                    mine = true;
                }
            }
            if (mine && size.matcher(rule.group(2)).find()) {
                found.add(selector);
            }
        }
        return found;
    }

    /** Il foglio senza commenti. */
    private static String read() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Il corpo della regola il cui selettore è esattamente questo; una e una sola. */
    private static String body(String css, String selector) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(1).strip().equals(selector)) {
                found.add(rule.group(2));
            }
        }
        assertThat(found).as("una regola per " + selector).hasSize(1);
        return found.get(0);
    }

    /** Il selettore della regola che contiene questa dichiarazione, con gli spazi ridotti. */
    private static String selectorOf(String css, String declaration) {
        StringBuilder all = new StringBuilder();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(2).replaceAll("\\s+", " ").contains(declaration)) {
                all.append(rule.group(1).strip()).append('\n');
            }
        }
        return all.toString();
    }
}
