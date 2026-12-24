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
 * <b>Le righe della libreria e delle schede prendono un dito da 44 punti</b> (taglio 4a, 26/09).
 *
 * <p>La lezione dei tagli 2 e 3, misurata con {@code elementFromPoint}: il margine interno sta sul
 * collegamento e non sulla tessera, o i dodici punti sopra e sotto non aprono niente (collegamento
 * alto 41 su una riga di 67); e ogni comando piccolo arriva a 44. Qui le dichiarazioni che lo fanno
 * vero - le frecce di chi non ha lo script, «Come si esegue» e «Trend carichi» sotto un esercizio. La libreria, con
 * «Esegui» sulla riga e «+ Nuovo allenamento» in fondo, non c'e' piu' dal 24/10: restano le righe di «Riordina». La
 * misura vera la prende il controllo nel browser, a 360 punti.
 */
class TheLibraryTakesAFingerTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("le righe di «Riordina»: il margine sul collegamento, non sulla tessera")
    void theLinkFillsTheRow() throws IOException {
        String css = read();
        String zero = selectorsOf(css, "padding: 0; gap: 0;");
        // Con i confini: un nome dentro a uno piu' lungo (.record-tile.plan-row-x) non vale.
        assertThat(zero).containsPattern("\\.record-tile\\.plan-row(?![\\w-])");
        assertThat(body(css, ".record-tile.plan-row > .record-open")).contains("padding:").contains("align-self: stretch");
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
        assertThat(body(css, ":is(.plan-read-item, .plan-create-exercise-card) button.plan-read-trend")).contains("min-height: 44px");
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
                // The one exception (23/12): while the notices are open over the Home they cover the bars too, and the page
                // that holds them goes above the bars with them. With no notice open the rule does not apply.
                if (one.strip().startsWith("body:has(.notices-pop.is-pop) ")) {
                    continue;
                }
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

}
