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
 * the parts of the home, the cards are lit from below, the page behind an open menu goes dark and blurred.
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

    @Test
    @DisplayName("la carta di Vetro è illuminata dal basso, quella di Bento no")
    void theCardIsLitFromBelow() throws Exception {
        Cascade css = Cascade.app();
        assertThat(css.winner(Cascade.chain(VETRO, "body", "main.app-shell", "section.card"), "--metal-face", PHONE).value())
                .contains("at 50% 100%, var(--glass-light)");
        assertThat(css.winner(Cascade.chain(BENTO, "body", "main.app-shell", "section.card"), "--metal-face", PHONE).value())
                .doesNotContain("radial-gradient");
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
