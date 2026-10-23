package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The ring runs from the palette's accent to its detail and through nothing else (Luca, 23/10: <i>«Gli anelli non hanno i colori
 * corretti»</i>, «solo i due colori della palette»).
 *
 * <p>Until then the middle stops were an interpolation in oklch between the two colours, which walks the short arc of the colour wheel
 * and so invents hues the palette does not contain: green, turquoise and blue on Neon; teal, olive and coral on Tiffany; orange,
 * greenish and ice on Atomic. And a second rule strengthened the chroma of that detour. The four stops are now {@code --accent},
 * {@code --accent}, {@code --accent-2}, {@code --accent-2}: the gradient between the two middle stops is a direct blend, and every
 * pixel of it is made of the two colours.
 *
 * <p>The values are not compared to a recipe: what is pinned is that the tokens name only the two palette tokens, and that no rule
 * outside that block re-declares them with a mix or an oklch ("one place per palette" - a second declaration is the drift that put the
 * detour back).
 */
class TheRingWearsOnlyThePaletteTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("the four ring stops are the accent and the detail, and nothing else")
    void theStopsAreTheTwoPaletteColours() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        int at = css.indexOf(":root {\n  --ring-1:");
        assertThat(at).as("the ring tokens are declared on :root").isGreaterThan(0);
        assertThat(css.substring(at, css.indexOf('}', at)))
                .contains("--ring-1: var(--accent);")
                .contains("--ring-2: var(--accent);")
                .contains("--ring-3: var(--accent-2);")
                .contains("--ring-4: var(--accent-2);")
                .doesNotContain("color-mix")
                .doesNotContain("oklch")
                .doesNotContain("#");
    }

    @Test
    @DisplayName("no other rule re-declares a ring stop")
    void nothingElseDeclaresAStop() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css.split("--ring-[1-4]:", -1).length - 1)
                .as("each of the four tokens is declared once")
                .isEqualTo(4);
    }
}
