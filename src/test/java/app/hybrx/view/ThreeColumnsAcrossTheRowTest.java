package app.hybrx.view;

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
 * Le tre colonne di una serie prendono la riga, e ognuna ha la sua icona.
 *
 * <p><b>Due richieste, una tabella.</b> Le colonne erano strette quanto il loro contenuto e tutte
 * spinte a sinistra, per non far attraversare all'occhio un vuoto fra «8» e «60»; il vuoto si era
 * spostato dall'altra parte, dove si vedeva: <i>"e fianco gli esercizi c'è troppo spazio, occupa
 * più spazio verso destra"</i>. E poi <i>"metti qualche icona carina"</i>, che qui vuol dire tre —
 * una per colonna, accanto alla parola e mai al posto suo.
 *
 * <p>Si verificano le <b>proprietà</b>, non i numeri: che le tre colonne dei valori si dividano la
 * riga in parti uguali e possano stringersi sotto il loro contenuto, e che ogni titolo di colonna
 * porti insieme un'icona del file condiviso e la sua chiave di testo. Un valore scritto qui — «16px
 * per il numero della serie» — sarebbe una prova che si rompe da sola al primo ritocco, e la via
 * più a portata di mano per rifarla verde è cancellarla.
 */
class ThreeColumnsAcrossTheRowTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Il blocco della griglia in sola lettura, senza i commenti che ne parlano. */
    private static String theGrid(String markup) {
        String drawn = markup.replaceAll("(?s)<!--.*?-->", "");
        int open = drawn.indexOf("<span class=\"plan-read-grid\"");
        assertThat(open).as("la griglia della lettura").isGreaterThan(0);
        return drawn.substring(open, drawn.indexOf("</span>", drawn.indexOf("plan-read-value")));
    }

    /** La regola CSS che porta quel nome, presa fino alla sua graffa chiusa. */
    private static String rule(String css, String selector) {
        int at = css.indexOf("\n" + selector + " {");
        assertThat(at).as("la regola " + selector).isGreaterThan(0);
        return css.substring(at, css.indexOf('}', at));
    }

    @Test
    @DisplayName("le tre colonne si dividono la riga, e possono stringersi")
    void theThreeColumnsShareTheRow() throws IOException {
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");
        String grid = rule(css, ".plan-read-grid");

        assertThat(grid)
                .as("tre colonne uguali che prendono quello che resta della riga")
                .contains("repeat(3, minmax(0, 1fr))")
                .as("e nessun ammasso a sinistra: era quello a lasciare mezza carta vuota")
                .doesNotContain("justify-content");
        assertThat(rule(css, ".plan-read-value"))
                .as("il numero sta in mezzo alla sua colonna, sotto il suo titolo")
                .contains("text-align: center");
    }

    /**
     * Un'icona non è mai da sola: la parola resta scritta accanto, come ovunque in questo file — chi
     * non riconosce la sagoma non deve perdere niente. E vengono tutte dal file condiviso, che è
     * l'unico posto in cui un disegno di questa applicazione esiste.
     */
    @Test
    @DisplayName("ogni titolo di colonna porta un'icona del file condiviso e la sua parola")
    void everyColumnHeadingHasAnIconAndItsWord() throws IOException {
        String grid = theGrid(read(BUILDER));

        Matcher labels = Pattern
                .compile("<span class=\"plan-read-lbl\">(.*?)</span>\\s*</span>", Pattern.DOTALL)
                .matcher(grid);
        int found = 0;
        while (labels.find()) {
            String label = labels.group(1);
            assertThat(label)
                    .as("l'icona viene dal file condiviso")
                    .contains("~{fragments/icons :: icon(")
                    .as("e la parola resta: l'icona non e' l'unica a dirlo")
                    .containsPattern("th:text=\"#\\{[^}]+}\"");
            found++;
        }
        assertThat(found).as("ripetizioni, carico, recupero").isEqualTo(3);
    }

    /**
     * Le tre icone prendono l'accento, tinta di categoria compresa. Il bilanciere altrove porta il
     * colore dell'allenamento — è così che una dashboard dice a colpo d'occhio di che famiglia è una
     * riga — ma qui le tre non sono tre famiglie: sono i titoli di tre colonne della stessa tabella,
     * e una in un altro colore si legge come una colonna a parte.
     *
     * <p>Dal 26/09 nell'accento da leggere, {@code --accent-text}: con volt nel tema chiaro
     * l'accento pieno è un giallo chiaro su una carta bianca, e le tre icone non si vedevano (il
     * controllo nel browser del taglio 4a). Resta un solo colore per tutte e tre.
     */
    @Test
    @DisplayName("le tre icone della tabella sono dello stesso colore")
    void theThreeIconsAreOneColour() throws IOException {
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(rule(css, ".plan-read-lbl > .ico"))
                .as("la tinta riscritta, non il colore: una regola che dipinge d'accento ignorando"
                        + " la tinta rimanda all'accento ogni icona di categoria che ci finisce")
                .contains("--ico-tint: var(--accent-text);")
                .contains("color: var(--ico-tint, var(--accent))");
        // E nessun'altra regola che raggiunge le tre icone rimette la tinta dell'accento pieno: una
        // regola dopo con un altro selettore restava verde (verifica delle prove, V14b).
        java.util.regex.Matcher rule = java.util.regex.Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                String part = one.strip();
                if (part.contains(".plan-read-lbl") && part.matches(".*\\.ico$")) {
                    assertThat(rule.group(2)).as(part)
                            .doesNotContainPattern("(?:--ico-tint|color)\\s*:\\s*var\\(--accent\\)");
                }
            }
        }
    }
}
