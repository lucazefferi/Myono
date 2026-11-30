package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A field the shared rule does not name is a field the browser draws by itself.
 *
 * <p>Reported from production: <i>"campo ora non è coerente con gli altri campi"</i>. The planning
 * form's time input was a squared grey rectangle with a native picker button, in a column of
 * rounded pills — because the one rule that gives a field its border, its radius and its padding
 * lists the input types it applies to, and {@code time} was not in the list.
 *
 * <p>Nothing warned. There is no default to inherit and no error to raise: an unnamed type simply
 * keeps the user agent's own styling, which on a dark card is the one that looks broken. It shows
 * only to somebody who opens that particular form, and only on a phone where the two shapes sit one
 * above the other.
 *
 * <p>So the list is checked against the templates instead of trusted. Every type an athlete types
 * into has to be in it; the types that are drawn some other way — a submit button, a checkbox, a
 * file picker — are named here as deliberately excluded rather than silently skipped.
 */
class FormFieldStyleTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /**
     * Drawn by rules of their own, on purpose. Each has its own block in the stylesheet. The range is the gym session's
     * length in «Nuovo piano» (30/11, `.plan-range`): a slider, not a box to type into, so no pill.
     */
    private static final Set<String> ALTROVE =
            Set.of("submit", "button", "reset", "hidden", "checkbox", "radio", "file", "image", "range");

    @Test
    @DisplayName("every input type an athlete types into is in the shared field rule")
    void everyTypedFieldIsStyled() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        // The rule is found by the property that makes it the field rule, not by a line number.
        int inizio = css.indexOf("input[type=\"text\"], input[type=\"email\"]");
        assertThat(inizio).as("the shared field rule is still there to be checked").isGreaterThan(0);
        String regola = css.substring(inizio, css.indexOf('}', inizio));

        Set<String> usati = new LinkedHashSet<>();
        Pattern tipo = Pattern.compile("<input\\b[^>]*?type=\"([a-z]+)\"", Pattern.DOTALL);
        try (Stream<Path> file = Files.walk(TEMPLATES)) {
            for (Path html : file.filter(p -> p.toString().endsWith(".html")).toList()) {
                Matcher m = tipo.matcher(Files.readString(html, StandardCharsets.UTF_8));
                while (m.find()) {
                    if (!ALTROVE.contains(m.group(1))) {
                        usati.add(m.group(1));
                    }
                }
            }
        }

        assertThat(usati).as("the templates use at least the types this test was written for")
                .contains("text", "number", "time");

        List<String> scoperti = usati.stream()
                .filter(t -> !regola.contains("input[type=\"" + t + "\"]"))
                .toList();
        assertThat(scoperti)
                .as("these types are used in a template and are not in the shared field rule, so the "
                        + "browser draws them its own way - square, in a column of rounded pills")
                .isEmpty();
    }

    /** And the picker buttons the browser draws in black are inverted on the dark theme. */
    @Test
    @DisplayName("the native date and time picker buttons are visible on a dark field")
    void thePickerButtonsAreVisible() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        for (String tipo : new String[] {"date", "time"}) {
            assertThat(css)
                    .as("the %s picker's own button is inverted, or it is black on a dark field", tipo)
                    .contains(":root:not([data-theme=\"light\"]) input[type=\"" + tipo
                            + "\"]::-webkit-calendar-picker-indicator");
        }
    }
}
