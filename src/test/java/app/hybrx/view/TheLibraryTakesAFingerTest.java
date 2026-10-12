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
 * <b>Le righe della libreria e delle schede prendono un dito da 44 punti</b> (taglio 4a, 26/09).
 *
 * <p>La lezione dei tagli 2 e 3, misurata con {@code elementFromPoint}: il margine interno sta sul
 * collegamento e non sulla tessera, o i dodici punti sopra e sotto non aprono niente (collegamento
 * alto 41 su una riga di 67); e ogni comando piccolo arriva a 44. Qui le dichiarazioni che lo fanno
 * vero - «Esegui» sulla riga, le frecce di chi non ha lo script, la riga di «Me la scrive Hybrx»,
 * «Come si esegue» e «Trend carichi» sotto un esercizio - e la guardia che nessun'altra regola
 * rimetta «Esegui» sotto i 44. La misura vera la prende il controllo nel browser, a 360 punti.
 */
class TheLibraryTakesAFingerTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("le righe della libreria: il margine sul collegamento, non sulla tessera")
    void theLinkFillsTheRow() throws IOException {
        String css = read();
        String zero = selectorsOf(css, "padding: 0; gap: 0;");
        // Con i confini: un nome dentro a uno piu' lungo (.record-tile.plan-row-x) non vale.
        assertThat(zero).containsPattern("\\.record-tile\\.plan-row(?![\\w-])");
        assertThat(body(css, ".record-tile.plan-row > .record-open")).contains("padding:").contains("align-self: stretch");
    }

    @Test
    @DisplayName("«Esegui» sulla riga: alto 44, largo quanto la sua parola")
    void theRunButtonTakesAFinger() throws IOException {
        String run = body(read(), ".plan-row > .plan-row-run > .plan-row-go");
        assertThat(run).contains("flex: 0 0 auto")
                // «width: auto» con il confine: «min-width: auto» lo conteneva, e «Esegui» tornava
                // largo quanto la riga restando verde (V38).
                .containsPattern("(?<![-\\w])width:\\s*auto");
        // Una sola altezza minima nella regola, 44: una seconda sotto, nella stessa regola, vince (V28).
        assertThat(Pattern.compile("(?<![-\\w])min-height:\\s*([^;]+);").matcher(run).results()
                .map(m -> m.group(1).strip()).toList()).containsExactly("44px");
    }

    /**
     * <b>«+ Nuova scheda» è un bottone pieno, alto 54</b> (verifiche del taglio 4a, 26/09): la richiesta era <i>«rendi più
     * evidente il comando per creare una nuova scheda e ingrandiscilo»</i>, e il ridisegno lo aveva lasciato piatto e
     * sceso a 51. Dal 09/10 sta in fondo all'elenco (mock A dell'08/10) ed è un {@code .btn.btn-primary}: la faccia e il
     * pieno sono quelli di tutti i bottoni, e qui si guarda l'altezza.
     */
    @Test
    @DisplayName("«+ Nuova scheda» è alto almeno 54, e nessun'altra regola lo abbassa")
    void theCreateCommandIsATileOf54() throws IOException {
        String css = read();
        String link = body(css, ".plan-new-bottom");
        Matcher min = Pattern.compile("(?<![-\\w])min-height:\\s*(\\d+)px").matcher(link);
        assertThat(min.find()).isTrue();
        assertThat(Integer.parseInt(min.group(1))).isGreaterThanOrEqualTo(54);
        List<String> others = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                String part = one.strip();
                if (part.matches(".*\\.plan-new-bottom(?:[.:][\\w-]+)*$")
                        && !part.equals(".plan-new-bottom")
                        && rule.group(2).matches("(?s).*(?:^|[;\\s])(?:height|min-height|max-height)\\s*:.*")) {
                    others.add(part);
                }
            }
        }
        assertThat(others).as("regole che rimettono l'altezza del comando").isEmpty();
    }

    @Test
    @DisplayName("le frecce di chi non ha lo script: 44 per 44")
    void theArrowsTakeAFinger() throws IOException {
        assertThat(body(read(), ".plan-row .exercise-move-btn"))
                .contains("width: 44px").contains("min-height: 44px");
    }

    @Test
    @DisplayName("«Come si esegue» e «Trend carichi» sotto un esercizio: 44 d'altezza")
    void theExerciseLinesTakeAFinger() throws IOException {
        String css = read();
        assertThat(body(css, ".plan-read-how > summary")).contains("min-height: 44px");
        assertThat(body(css, ".plan-read-item button.plan-read-trend")).contains("min-height: 44px");
    }

    /**
     * <b>Una regola scritta dopo, più specifica, rimetteva la misura</b>: è successo alle frecce
     * dell'agenda (verifica delle prove, 26/09). Solo la regola che fa il bersaglio dice l'altezza di
     * «Esegui».
     */
    @Test
    @DisplayName("nessun'altra regola rimette l'altezza di «Esegui»")
    void noOtherRuleTakesTheHeightBack() throws IOException {
        assertThat(heights(read())).containsExactly(".plan-row > .plan-row-run > .plan-row-go");
    }

    @Test
    @DisplayName("la guardia vede una regola scritta dopo")
    void theGuardSeesALaterRule() {
        String sheet = String.join("\n",
                ".plan-row > .plan-row-run > .plan-row-go { min-height: 44px; width: auto; }",
                ".plan-cards .plan-row-go { min-height: 36px; }",
                ".plan-row-go:hover { color: var(--ink); }",
                "@media (max-width: 390px) { .plan-row .plan-row-go { height: 36px } }");
        assertThat(heights(sheet)).hasSize(3);
    }

    /**
     * <b>«Annulla» e «Salva modifiche» dopo un trascinamento prendono il dito anche in fondo alla
     * pagina</b> (controllo nel browser del 26/09). La barra del salva è fissa ma vive dentro a
     * {@code <main>}, e {@code .app-shell} fa un contesto di impilamento a {@code z-index: 1}: il piè
     * di pagina, dopo di lui e allo stesso livello, le si dipingeva sopra. Con due schede la libreria
     * nuova è alta 996 punti e, scorsa in fondo, il piè di pagina arriva dove sta la barra:
     * {@code elementFromPoint} al centro di «Annulla» restituiva il marchio del piè di pagina, e il
     * tocco non annullava niente. Il contenuto della pagina sta sopra al piè di pagina, sotto alla
     * barra in alto e a quella in basso (30).
     */
    @Test
    @DisplayName("il contenuto della pagina, e quindi la barra del salva, sta sopra al piè di pagina")
    void theSaveBarIsAboveTheFooter() throws IOException {
        String css = read();
        int shell = zIndex(css, ".app-shell");
        int footer = zIndex(css, ".site-footer");
        assertThat(shell).isGreaterThan(footer).isLessThan(30);
        // E nessun'altra regola che raggiunge la cornice la rimette sotto: «main.app-shell» scritta
        // dopo con z-index 1 restava verde (V12b).
        assertThat(zIndexesOfTheShell(css)).allSatisfy(z -> assertThat(z).isGreaterThan(footer).isLessThan(30));
        assertThat(zIndexesOfTheShell(css + "\nmain.app-shell { z-index: 1; }")).as("la guardia la vede").contains(1);
    }

    /** Gli z-index di ogni regola il cui selettore finisce sulla cornice della pagina. */
    private static List<Integer> zIndexesOfTheShell(String css) {
        List<Integer> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            Matcher z = Pattern.compile("z-index:\\s*(-?\\d+)").matcher(rule.group(2));
            if (!z.find()) {
                continue;
            }
            for (String one : rule.group(1).split(",")) {
                if (one.strip().matches("(?:.*[\\s>+~])?[\\w-]*\\.app-shell(?:[.:\\[][^\\s>+~]*)?")) {
                    found.add(Integer.parseInt(z.group(1)));
                    break;
                }
            }
        }
        return found;
    }

    /** Lo z-index che le regole con esattamente questo selettore dichiarano: uno solo. */
    private static int zIndex(String css, String selector) {
        List<Integer> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            Matcher z = Pattern.compile("z-index:\\s*(\\d+)").matcher(rule.group(2));
            if (rule.group(1).strip().equals(selector) && z.find()) {
                found.add(Integer.parseInt(z.group(1)));
            }
        }
        assertThat(found).as("uno z-index per " + selector).hasSize(1);
        return found.get(0);
    }

    private static List<String> heights(String css) {
        List<String> found = new ArrayList<>();
        Pattern size = Pattern.compile("(?:^|[;\\s{])(?:height|min-height|max-height|padding|padding-block)\\s*:");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            String selector = rule.group(1).strip();
            for (String one : selector.split(",")) {
                if (one.strip().matches(".*\\.plan-row-go(?:[.:][\\w-]+)*$") && size.matcher(rule.group(2)).find()) {
                    found.add(selector.replaceAll("^@media[^{]*", "").strip());
                    break;
                }
            }
        }
        return found;
    }

    /** Il corpo della regola il cui selettore è esattamente questo; una e una sola. */
    private static String body(String css, String selector) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(1).strip().replaceAll("\\s+", " ").equals(selector)) {
                found.add(rule.group(2));
            }
        }
        assertThat(found).as("una regola per " + selector).hasSize(1);
        return found.get(0);
    }

    /** I selettori delle regole che contengono questa dichiarazione. */
    private static String selectorsOf(String css, String declaration) {
        StringBuilder all = new StringBuilder();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(2).replaceAll("\\s+", " ").contains(declaration)) {
                all.append(rule.group(1).strip()).append('\n');
            }
        }
        return all.toString();
    }

    /**
     * <b>Le righe del primo passo di «Nuovo allenamento» si toccano tutte</b> (12/10): la prima versione
     * aveva il margine sulla tessera, e il collegamento era alto 41 su una riga di 67 - la stessa misura
     * della lezione del 26/09, ritrovata nel browser a 360 punti. E lo sfondo della disciplina di prima
     * («Indietro») copriva solo quei 41. Chiesto alla cascata, con e senza script.
     */
    @Test
    @DisplayName("il primo passo: il margine sul collegamento, la tessera senza")
    void theSportRowIsAllLink() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> tile = Cascade.chain("html", "body", "main.app-shell", "section.card.plan-create",
                "div.plan-create-sport-step", "ul.record-list.plan-sport-rows", "li.record-tile.plan-sport-row");
        List<Cascade.El> link = new ArrayList<>(tile);
        link.add(Cascade.El.of("a.record-open"));
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(Cascade.px(css.winner(tile, "padding-top", where))).as("la tessera").isZero();
            assertThat(Cascade.px(css.winner(tile, "padding-left", where))).as("la tessera").isZero();
            assertThat(Cascade.px(css.winner(link, "padding-top", where))).as("il collegamento").isEqualTo(12);
            assertThat(css.winner(link, "align-self", where).value()).isEqualTo("stretch");
        }
    }
}
