package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 21/12, with the check-up sheet: «Dev'essere molto più evidente, contornato di accento e metti box di testo due righe
 * almeno», then «Contorna tutto il box non quello di testo». The card of «Come stai oggi?» wears a border in the two colours of the palette (the accent alone until 02/01), and its
 * text box is two lines tall even when empty.
 */
class TheCheckUpBoxIsEasyToSeeTest {

    @Test
    @DisplayName("la carta di «Come stai oggi?» ha il bordo nell'accento, e la casella almeno due righe")
    void theBoxIsBorderedAndTwoLinesTall() throws Exception {
        String sheets = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                + Files.readString(Path.of("src/main/resources/static/css/checkin.css"), StandardCharsets.UTF_8);
        Cascade css = Cascade.ofText(sheets);
        Cascade.Context phone = new Cascade.Context(360, true, false);
        for (String root : List.of("html[data-style=galassia]", "html[data-style=bento]")) {
            List<Cascade.El> card = Cascade.chain(root, "body", "dialog.checkin-dialog", "div.checkin-form",
                    "div.checkin-say");
            assertThat(css.winner(card, "border", phone).value()).as(root).isEqualTo("1.5px solid transparent");
            assertThat(css.winner(card, "background", phone).value()).as(root + ": il bordo va da un colore all'altro")
                    .contains("var(--accent), var(--accent-2)) border-box");
            List<Cascade.El> box = Cascade.chain(root, "body", "dialog.checkin-dialog", "div.checkin-form",
                    "div.checkin-say", "form.checkin-say-form", "textarea");
            assertThat(css.winner(box, "min-height", phone).value()).as(root).isEqualTo("calc(3em + 16px)");
        }
        assertThat(Files.readString(Path.of("src/main/resources/templates/fragments/daily-check-in.html"), StandardCharsets.UTF_8))
                .contains("<textarea id=\"checkin-say-text\" name=\"testo\" rows=\"2\"");
    }
}
