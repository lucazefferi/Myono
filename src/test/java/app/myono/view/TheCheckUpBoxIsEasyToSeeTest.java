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
 * almeno». The box of «Come stai oggi?» wears the accent border and is two lines tall even when empty.
 */
class TheCheckUpBoxIsEasyToSeeTest {

    @Test
    @DisplayName("la casella di «Come stai oggi?» ha il bordo nell'accento e almeno due righe")
    void theBoxIsBorderedAndTwoLinesTall() throws Exception {
        String sheets = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                + Files.readString(Path.of("src/main/resources/static/css/checkin.css"), StandardCharsets.UTF_8);
        Cascade css = Cascade.ofText(sheets);
        Cascade.Context phone = new Cascade.Context(360, true, false);
        for (String root : List.of("html[data-style=galassia]", "html[data-style=bento]")) {
            List<Cascade.El> form = Cascade.chain(root, "body", "dialog.checkin-dialog", "div.checkin-form",
                    "div.card.checkin-say", "form.checkin-say-form");
            assertThat(css.winner(form, "border", phone).value()).as(root).isEqualTo("1.5px solid var(--accent)");
            List<Cascade.El> box = Cascade.chain(root, "body", "dialog.checkin-dialog", "div.checkin-form",
                    "div.card.checkin-say", "form.checkin-say-form", "textarea");
            assertThat(css.winner(box, "min-height", phone).value()).as(root).isEqualTo("calc(3em + 16px)");
        }
        assertThat(Files.readString(Path.of("src/main/resources/templates/fragments/daily-check-in.html"), StandardCharsets.UTF_8))
                .contains("<textarea id=\"checkin-say-text\" name=\"testo\" rows=\"2\"");
    }
}
