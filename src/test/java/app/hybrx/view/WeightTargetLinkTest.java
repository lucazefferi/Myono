package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The quick link to the target weight, and the cascade collision waiting underneath it.
 *
 * <p>The link borrows its shape from {@code .sync-line} — the tappable pill with the arrow — and
 * then asks to look different: <em>"deve avere un leggero margine alto e deve essere piu' colorata e
 * leggermente piu' grande"</em>. Both classes are on the same element, so the two rules fight over
 * colour, border and size, and specificity decides. Written with one class the override loses:
 * {@code .sync-line} and {@code .weight-target-link} weigh the same, and {@code .sync-line} is
 * declared later in the sheet, so it wins every shared property. The page would render with the
 * plain grey line and nothing at all would look broken — which is what makes this worth a test
 * rather than a look.
 *
 * <p>So what is pinned is the mechanism, not the taste: the override selector carries both classes,
 * and the hover carries both as well because {@code .sync-line:hover} is the rule it has to beat.
 * The exact colours can change; they are read from the accent tokens on purpose, so the link follows
 * whichever palette is chosen, black-and-white included.
 */
class WeightTargetLinkTest {

    private static final Path SHEET = Path.of("src/main/resources/static/css/app.css");
    private static final Path PAGE = Path.of("src/main/resources/templates/weight/index.html");

    @Test
    @DisplayName("the link is drawn on the weight page as a sync line")
    void thePageDrawsIt() throws IOException {
        assertThat(read(PAGE))
                .as("the link keeps the tappable shape it inherits")
                .contains("class=\"sync-line weight-target-link\"")
                .as("and it goes to the goals page, where the target is actually edited")
                .contains("@{/goals#goals-weight}");
    }

    @Test
    @DisplayName("the override outweighs the rule it overrides")
    void itBeatsTheSyncLine() throws IOException {
        String sheet = read(SHEET);

        assertThat(sheet)
                .as("one class alone loses to .sync-line, which is declared later in the sheet")
                .contains(".sync-line.weight-target-link {")
                .as("and the hover has .sync-line:hover to beat, so it needs both classes too")
                .contains(".sync-line.weight-target-link:hover {");

        String rule = between(sheet, ".sync-line.weight-target-link {", "}");
        assertThat(rule)
                .as("a leading margin, so it reads as its own thing under the weigh-in")
                .contains("margin-top")
                .as("more colour than the grey line it comes from")
                .contains("var(--accent-soft)")
                .as("colour that follows the chosen palette rather than a hand-written hex")
                .contains("var(--accent-line)")
                .as("and a little larger than the line it comes from")
                .contains("min-height: 50px");
    }

    /** The body of the first rule opening with {@code start}. */
    private static String between(String sheet, String start, String end) {
        int from = sheet.indexOf(start) + start.length();
        return sheet.substring(from, sheet.indexOf(end, from));
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
