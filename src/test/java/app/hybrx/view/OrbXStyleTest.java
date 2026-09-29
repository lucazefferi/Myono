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
 * Every literal X control is one component, and every icon that can be pressed sits on a small tile.
 *
 * <p>Until 27/09 the visible control was deliberately just the X: the 44px box an invisible touch
 * target, with no face, border or shadow. Then Luca, circling share, charts and X on the last-session
 * card: <i>«Queste tre icone includile in riquadri e rendili bombati con spessore ma da 2px anziché 4
 * (tutte le icone cliccabili devono avere spessore 2px e bombatura, ombre luci e bordi)»</i>. The box
 * is still the target and still draws nothing itself; the tile is its {@code ::before}, at most 36
 * points and centred, so that no row changes size - and the tests ask the cascade for it.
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
    @DisplayName("X controls keep a 44px target, and the element itself draws no button surface")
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
                .as("la tessera e' il ::before, e nient'altro disegna attorno al glifo: niente cerchio")
                .doesNotContain("::after")
                .doesNotContain("border-radius: 50%")
                .as("e niente che giri o che si accenda")
                .doesNotContain("rotate(")
                .doesNotContain("--orb-x-color")
                .doesNotContain("glow");
        assertThat(css)
                .as("questa invece riguarda tutto il foglio: delete-x non deve tornare a"
                        + " disegnarsi un bottone suo")
                .doesNotContain("button.delete-x {");
    }

    /** I segni che si premono, con la catena vera: condividi, grafici e X sulla carta dell'ultima sessione,
     * condividi e X nello storico, la X di un foglio, il + della testata, la X del menu. */
    private static final List<List<Cascade.El>> SEGNI = List.of(
            Cascade.chain("html", "body", "main.app-shell", "section#last-session.card.last-session",
                    "div.last-session-block", "div.record-tile.last-session-row", "div.last-session-tools",
                    "button.rbtn.orb-x.session-share"),
            Cascade.chain("html", "body", "main.app-shell", "section#last-session.card.last-session",
                    "div.last-session-block", "div.record-tile.last-session-row", "div.last-session-tools",
                    "a.orb-x.last-session-charts"),
            Cascade.chain("html", "body", "main.app-shell", "section#last-session.card.last-session",
                    "div.last-session-block", "div.record-tile.last-session-row", "div.last-session-tools",
                    "form.session-delete", "button.rbtn.delete-x.orb-x"),
            Cascade.chain("html", "body", "main.app-shell", "section.card", "ul.record-list", "li.record-tile.history-tile",
                    "div.history-tools", "button.rbtn.orb-x.history-share"),
            Cascade.chain("html", "body", "main.app-shell", "section.card", "ul.record-list", "li.record-tile.history-tile",
                    "div.history-tools", "form", "button.rbtn.delete-x.orb-x"),
            Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog", "header.checkin-dialog-head", "a.orb-x"),
            Cascade.chain("html", "body", "main.app-shell", "header.page-top.has-sign", "div.page-top-signs", "a.page-top-sign"),
            Cascade.chain("html", "body", "aside.menu-panel", "div.menu-head", "label.rbtn.menu-close.orb-x"));

    /**
     * Ogni segno poggia su una tessera: la faccia bombata dei bottoni, il loro taglio, il fianco da due dei
     * segni e l'ombra corta - chiesto alla cascata sul {@code ::before}, nei due temi, perché una regola
     * scritta dopo che la spegne resterebbe invisibile a una prova che cerca «una regola con…». E
     * l'elemento stesso resta senza fondo né ombre: la tessera è una, sotto al glifo.
     */
    @Test
    @DisplayName("ogni icona che si preme poggia su una tessera bombata da 2px, nei due temi")
    void everySignSitsOnADomedTile() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        for (List<Cascade.El> segno : SEGNI) {
            for (boolean chiaro : new boolean[] {false, true}) {
                Cascade sheet = chiaro ? light : dark;
                List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(segno) : segno;
                String dove = segno.get(segno.size() - 1) + (chiaro ? " in chiaro" : " in scuro");

                Cascade.Winner faccia = sheet.winner(chain, "background", Cascade.Context.PHONE, "::before");
                assertThat(faccia).as("la tessera di %s", dove).isNotNull();
                assertThat(faccia.value()).as("la faccia bombata di %s (vince «%s»)", dove, faccia.selector())
                        .isEqualTo("var(--button-face)");
                Cascade.Winner ombre = sheet.winner(chain, "box-shadow", Cascade.Context.PHONE, "::before");
                assertThat(ombre.value().replaceAll("\\s+", " "))
                        .as("il taglio, il fianco da due, l'ombra corta: %s (vince «%s»)", dove, ombre.selector())
                        .isEqualTo("var(--button-bevel), var(--sign-edge), var(--shadow-tile)");
                assertThat(sheet.winner(chain, "content", Cascade.Context.PHONE, "::before").value())
                        .as("la tessera si disegna: %s", dove).isEqualTo("\"\"");

                Cascade.Winner fondo = sheet.winner(chain, "background", Cascade.Context.PHONE);
                if (fondo != null) {
                    assertThat(fondo.value()).as("l'elemento stesso non ha fondo: %s (vince «%s»)", dove, fondo.selector())
                            .isEqualTo("transparent");
                }
            }
        }
    }

    /** Due gradini fino a {@code 2px 2px}, del colore della tessera; dal 28/09 spessi quanto il fianco dei bottoni. */
    @Test
    @DisplayName("il fianco dei segni è di due gradini e arriva a 2px, nei due temi")
    void theSignSideIsTwoPixelsThick() throws IOException {
        String css = read(APP);
        for (boolean light : new boolean[] {false, true}) {
            String block = ButtonDominoStyleTest.perElementBlock(css, light);
            String rampa = ButtonDominoStyleTest.token(block, "--sign-edge");
            assertThat(rampa.split("px 0 0", -1).length - 1).as("i gradini di «%s»", rampa).isEqualTo(2);
            assertThat(rampa).contains("1px 1px 0 0").contains("2px 2px 0 0").contains("var(--solid)");
            Matcher last = Pattern.compile("(\\d+)px \\1px 0 0").matcher(ButtonDominoStyleTest.token(block, "--button-edge"));
            int bottone = 0;
            while (last.find()) {
                bottone = Math.max(bottone, Integer.parseInt(last.group(1)));
            }
            assertThat(bottone).as("un segno non è più spesso di un bottone (2 anche i bottoni, dal 28/09)")
                    .isGreaterThanOrEqualTo(2);
        }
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
