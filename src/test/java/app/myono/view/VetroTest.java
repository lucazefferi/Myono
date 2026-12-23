package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.controller.DashboardController;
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
 * Vetro, the second style (22/12, Luca: «Misto ok implementalo al posto di galassia»; stored as {@code galassia}): the bar holds
 * the parts of the home, every box has the glass of the home, the page behind an open menu goes dark and blurred.
 */
class VetroTest {

    private static final String VETRO = "html[data-style=galassia]";
    private static final String BENTO = "html[data-style=bento]";
    private static final Cascade.Context PHONE = new Cascade.Context(390, true, false);

    @Test
    @DisplayName("la barra ha le parti della Home, tutte e nel loro ordine")
    void theBarHoldsThePartsOfTheHome() throws IOException {
        String layout = read("src/main/resources/templates/layout.html");
        int from = layout.indexOf("<nav class=\"bottom-bar\"");
        String bar = layout.substring(from, layout.indexOf("</nav>", from));
        List<String> parts = new ArrayList<>();
        Matcher cell = Pattern.compile("data-home-part=\"(\\w+)\"|th:each=\"part : \\$\\{ \\{'(\\w+)', '(\\w+)'\\} \\}\"").matcher(bar);
        while (cell.find()) {
            for (int g = 1; g <= 3; g++) {
                if (cell.group(g) != null) {
                    parts.add(cell.group(g));
                }
            }
        }
        assertThat(parts).isEqualTo(DashboardController.HOME_TABS);
    }

    /**
     * Luca, 22/12: «Le altre sezioni hanno colore sfondo diversi dalla home». The page behind was the same to the pixel; the boxes
     * in the parts were the navy of the palette, while the home's are neutral glass.
     */
    @Test
    @DisplayName("i riquadri delle altre parti hanno lo stesso vetro della Home, e solo in Vetro")
    void thePartsHaveTheGlassOfTheHome() throws Exception {
        Cascade css = Cascade.app();
        String home = css.winner(Cascade.chain(VETRO, "body", "main.app-shell", "div.vetro-hero"), "background", PHONE).value();
        assertThat(home).isEqualTo("var(--glass-lit)");
        for (String part : List.of("section#sezione-allenamenti.card.home-section", "section#sezione-programma.card.home-section")) {
            assertThat(inThePart(css, VETRO, part)).as(part).isEqualTo(home);
            assertThat(inThePart(css, BENTO, part)).as(part + " in Bento").isNotEqualTo(home);
        }
        // Food is not a card of its own: read from the sheet, because Cascade does not weigh the path inside its «:is()».
        assertThat(read("src/main/resources/static/css/app.css"))
                .contains(".home-slide > #nutrition > .nutrition-today { background: var(--glass-lit); }");
        // A card of any other page of the style.
        assertThat(css.winner(Cascade.chain(VETRO, "body", "main.app-shell", "section.card"), "--metal-face", PHONE).value())
                .isEqualTo("var(--glass) border-box");
    }

    private static String inThePart(Cascade css, String style, String part) {
        return css.winner(Cascade.chain(style, "body", "main.app-shell[data-home-tab]", "div.home-track", "div.home-slide", part),
                "background", PHONE).value();
    }

    @Test
    @DisplayName("dietro ai Comandi Rapidi e al menu la pagina è sfocata, e solo in Vetro")
    void thePageBehindIsBlurred() throws IOException {
        String css = read("src/main/resources/static/css/app.css");
        for (String box : List.of(".actions-toggle", ".menu-toggle")) {
            assertThat(css).contains(":root[data-style=\"galassia\"] body:has(> " + box + ":checked) > :is(main, nav.top, .site-footer");
        }
        assertThat(css).contains(".menu-toggle:checked) > :is(main, nav.top, .site-footer, .bottom-bar) { filter: blur(var(--behind-blur)); }")
                .contains("\n.actions-scrim { display: none; }");
    }

    /** The home of the other style is another page: until it is drawn again, one hero would show under the rules of the other. */
    @Test
    @DisplayName("cambiando stile in Home il contenuto sfuma via finché la pagina non è ridisegnata, e torna se non si è salvato")
    void theHomeFadesWhileItChangesStyle() throws Exception {
        String app = read("src/main/resources/static/js/app.js");
        int from = app.indexOf("var redraw = field === 'style' && window.location.pathname === '/dashboard';");
        assertThat(from).as("solo lo stile, e solo in Home").isPositive();
        assertThat(app.substring(from, app.indexOf("});\n", app.indexOf(".catch(", from))))
                .containsSubsequence("classList.toggle('is-changing-style', redraw)", "redirect: 'manual'",
                        "if (redraw) window.location.reload();", ".catch(", "classList.remove('is-changing-style')");
        assertThat(Cascade.app().winner(Cascade.chain("html.is-changing-style", "body", "main.app-shell"), "opacity", PHONE).value())
                .isEqualTo("0");
    }

    /** The row of tabs kept the first card off the welcome, and Vetro does not draw the row: they touched (23/12). */
    @Test
    @DisplayName("il benvenuto di chi è appena arrivato sta staccato dalla prima carta della Home")
    void theWelcomeKeepsItsRoom() throws IOException {
        assertThat(Cascade.app().winner(Cascade.chain(VETRO, "body", "main.app-shell[data-home-tab]", "form.card.plan-adapts.welcome-card"),
                "margin-bottom", PHONE).value()).isEqualTo("16px");
    }

    @Test
    @DisplayName("quello che disegna solo Vetro non compare in Bento")
    void onlyVetroHidesInBento() throws Exception {
        assertThat(read("src/main/resources/static/css/app.css"))
                .contains(":root:not([data-style=\"galassia\"]) .only-vetro { display: none; }");
    }

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }
}
