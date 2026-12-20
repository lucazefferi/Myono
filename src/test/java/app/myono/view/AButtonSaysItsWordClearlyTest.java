package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The word on a button is read at a glance (19/12, Luca: «non mi piacciono le scritte in bianco così piccole dentro tutti i
 * bottoni, si leggono male»): 16 at the second weight of the house face, 14 on a small button, and the corner of a tile
 * (12, the mock 3a). Asked of the cascade, in both styles, so a later rule cannot take it back.
 */
class AButtonSaysItsWordClearlyTest {

    @Test
    @DisplayName("la parola di un bottone è 16 a peso 500, 14 su un bottone piccolo, con gli angoli da 12")
    void theWordIsReadable() throws Exception {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        for (String root : List.of("html[data-style=galassia]", "html[data-style=bento]")) {
            List<Cascade.El> primary = Cascade.chain(root, "body", "main.app-shell", "section.card", "a.btn.btn-primary");
            assertThat(css.winner(primary, "font-size", phone).value()).as(root).isEqualTo("16px");
            assertThat(css.winner(primary, "font-weight", phone).value()).as(root).isEqualTo("500");
            assertThat(css.winner(primary, "border-radius", phone).value()).as(root).isEqualTo("var(--r-button)");
            List<Cascade.El> small = Cascade.chain(root, "body", "main.app-shell", "section.card", "button.btn.btn-secondary.btn-sm");
            assertThat(css.winner(small, "font-size", phone).value()).as(root + " piccolo").isEqualTo("14px");
            assertThat(css.winner(small, "font-weight", phone).value()).as(root + " piccolo").isEqualTo("500");
            List<Cascade.El> command = Cascade.chain(root, "body", "main.app-shell", "section.card", "div.agenda-commands",
                    "div.agenda-command-row", "a.agenda-command");
            assertThat(css.winner(command, "font-size", phone).value()).as(root + " Riorganizza").isEqualTo("16px");
            assertThat(css.winner(command, "font-weight", phone).value()).as(root + " Riorganizza").isEqualTo("500");
        }
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css")))
                .contains("--r-button: 12px;");
    }
}
