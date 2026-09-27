package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every literal X control is one component.
 *
 * <p>The visible control is deliberately just the X. The 44px box remains as an invisible touch
 * target, but it has no face, border, shadow, glow, circle or animation.
 */
class OrbXStyleTest {

    private static final Path APP = Path.of("src/main/resources/static/css/app.css");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path PLAN =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path HISTORY =
            Path.of("src/main/resources/templates/fragments/workout-history.html");
    private static final Path NUTRITION =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    private static final Path DAILY =
            Path.of("src/main/resources/templates/fragments/daily-check-in.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("every application X control uses the shared X component")
    void everyCrossUsesTheSharedComponent() throws IOException {
        assertThat(read(LAYOUT))
                .contains("class=\"rbtn menu-close orb-x\"")
                // Il segno e' diventato un disegno: "icone modifica e cancella cosi' in tutta la
                // app". La garanzia e' la stessa di prima - una X sola per tutta l'applicazione -
                // quindi l'asserzione si sposta sul componente nuovo invece di sparire.
                .contains("icon('remove')");
        assertThat(read(PLAN))
                .contains("class=\"plan-exercise-remove delete-x orb-x\"")
                .contains("class=\"rbtn delete-x orb-x\"");
        assertThat(read(HISTORY)).contains("class=\"rbtn delete-x orb-x\"");
        assertThat(read(NUTRITION)).contains("class=\"rbtn delete-x orb-x\"");
        assertThat(read(DAILY)).contains("class=\"checkin-close orb-x\"");
    }

    @Test
    @DisplayName("X controls keep a 44px target but draw no button surface")
    void xIsOnlyAVisibleGlyph() throws IOException {
        String css = read(APP);
        int start = css.indexOf("button.orb-x,");
        String rule = css.substring(start, css.indexOf('}', start));

        assertThat(rule)
                .contains("width: 44px;")
                .contains("height: 44px;")
                .contains("border: 0;")
                .contains("border-radius: 0;")
                .contains("background: transparent;")
                .contains("box-shadow: none;")
                .doesNotContain("var(--metal-face)")
                .doesNotContain("var(--button-")
                .doesNotContain("var(--lift-edge)")
                .doesNotContain("var(--shadow-card)");
    }

    /**
     * <b>Le assenze si verificano sulle regole della X, non su tutto il foglio.</b>
     *
     * <p>Questo test e' nato con {@code doesNotContain("rotate(90deg)")} sull'intero
     * {@code app.css}, ed e' arrivato rosso: quella rotazione esiste da mesi e non ha niente a che
     * fare con le X — e' il triangolino che gira quando si apre una fisarmonica, in quattro punti
     * diversi. Una X con una rotazione addosso sarebbe passata lo stesso se fosse stata scritta come
     * {@code rotate(45deg)}, quindi il controllo non proteggeva nemmeno la cosa che diceva.
     *
     * <p>E' la trappola che questo repository ha gia' documentato dieci volte, nella sua forma
     * peggiore: <b>i controlli che verificano un'ASSENZA falliscono aperti o falliscono a caso</b>,
     * perche' la parola cercata compare quasi sempre anche da qualche altra parte. Il rimedio e'
     * sempre lo stesso: restringere il testo su cui si cerca a quello di cui si parla.
     */
    @Test
    @DisplayName("the X has no glow, rotation or pressed button face")
    void xHasNoEffects() throws IOException {
        String css = read(APP);
        String rules = rulesMentioning(css, "orb-x");

        assertThat(rules)
                .contains(".orb-x .ico {")
                .contains("transform: none;")
                .contains("button.orb-x:active {")
                .contains("background: transparent;")
                .contains("box-shadow: none;");
        assertThat(rules)
                .as("niente cerchio disegnato attorno al glifo")
                .doesNotContain("::before")
                .doesNotContain("::after")
                .as("e niente che giri o che si accenda")
                .doesNotContain("rotate(")
                .doesNotContain("--orb-x-color")
                .doesNotContain("glow");
        assertThat(css)
                .as("questa invece riguarda tutto il foglio: delete-x non deve tornare a"
                        + " disegnarsi un bottone suo")
                .doesNotContain("button.delete-x {");
    }

    /**
     * Le regole il cui selettore nomina qualcosa, selettore e corpo, una dietro l'altra.
     *
     * <p>Una scansione a mano e non un'espressione regolare: il foglio porta commenti lunghissimi, e
     * un'alternanza ripetuta su un file di dodicimila righe e' gia' costata uno
     * {@code StackOverflowError} a un altro test di questo repository — un guasto che sembra un
     * guasto dello strumento invece di una prova rossa.
     */
    private static String rulesMentioning(String css, String name) {
        StringBuilder found = new StringBuilder();
        String clean = css.replaceAll("(?s)/\\*.*?\\*/", "");
        int at = 0;
        while (true) {
            int open = clean.indexOf('{', at);
            if (open < 0) {
                return found.toString();
            }
            int close = clean.indexOf('}', open);
            if (close < 0) {
                return found.toString();
            }
            int previous = clean.lastIndexOf('}', open);
            String selector = clean.substring(previous + 1, open);
            if (selector.contains(name)) {
                found.append(selector).append('{').append(clean, open + 1, close).append("}\n");
            }
            at = close + 1;
        }
    }
}
