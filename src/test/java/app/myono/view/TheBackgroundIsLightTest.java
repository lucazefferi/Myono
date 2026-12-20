package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The light background, C1 (19/12, Luca, with a video of another app: «Mi piacciono i colori degli sfondi, che non sono
 * pesanti come i nostri attuali», then «C1» among three mocks): a navy page, cards one step lighter and flat - no metal light,
 * no brushing, no accent glow in the corner, no side and no shadow - with a thin bluish line, and the tiles inside a card one
 * step lighter again. Asked of the cascade in both styles.
 */
class TheBackgroundIsLightTest {

    @Test
    @DisplayName("niente ombra, fianco né filo di luce: i gettoni della carta sono trasparenti")
    void theShadowsAreGone() throws Exception {
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        assertThat(sheet).contains("--shadow-card: 0 0 0 0 transparent;").contains("--shadow-tile: 0 0 0 0 transparent;")
                .contains("--edge-lit: inset 0 0 0 0 transparent;")
                .doesNotContain("radial-gradient(130% 90% at 0 0, color-mix(in srgb, var(--accent) 16%, transparent)");
    }

    @Test
    @DisplayName("il magenta resta pieno anche come testo, sul logo, sulle cifre e sulle icone dei cartigli")
    void theMagentaIsAsBefore() throws Exception {
        // Luca, 20/12, sul rosa schiarito verso il bianco per il contrasto sulle carte di C1: «Hai cambiato il colore del
        // magenta», poi «Imposta magenta uguale a prima ovunque».
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        String root = sheet.substring(sheet.indexOf(":root {"), sheet.indexOf("\n}", sheet.indexOf(":root {")));
        assertThat(root).contains("--accent-text: var(--accent);").doesNotContain("--accent-text: color-mix(");
    }

    @Test
    @DisplayName("la tavolozza di partenza ha il fondo blu notte, le carte un gradino più chiare e le tessere un altro")
    void theNavySteps() throws Exception {
        String root = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        String first = root.substring(root.indexOf(":root {"), root.indexOf("}", root.indexOf("  --bg:")));
        assertThat(first).contains("--bg: #0f1d38;").contains("--surface: #17294b;").contains("--surface-2: #1b2e52;");
    }

    @Test
    @DisplayName("in Galassia e in Bento una carta è piatta: niente luce, spazzolatura, alone d'angolo, fianco né ombra")
    void theCardIsFlat() throws Exception {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        for (String style : List.of("html[data-style=galassia]", "html[data-style=bento]")) {
            List<Cascade.El> card = Cascade.chain(style, "body", "main.app-shell", "section.card");
            assertThat(css.winner(card, "--metal-face", phone).value()).as(style)
                    .isEqualTo("linear-gradient(var(--solid), var(--solid))");
            assertThat(css.winner(card, "background", phone).value()).as(style).isEqualTo("var(--metal-face)");
            for (String token : List.of("--lift-edge")) {
                assertThat(css.winner(card, token, phone).value()).as(style + " " + token).isEqualTo("0 0 0 0 transparent");
            }
            assertThat(css.winner(card, "border", phone).value()).as(style).isEqualTo("1px solid var(--line)");
        }
    }
}
