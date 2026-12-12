package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The grey notes have one rule (11/12, Luca: «tutti i messaggi grigi di spiegazione in app sono spaziati male e messi a caso,
 * dai una regola gradevole»): a grey paragraph straight under a card, a section, a form or a sheet is 13 with a 1.5 line, and
 * a grey figure inside a component keeps its own size. The spacing (8 from what a note explains) is
 * written with a sibling selector, which {@link Cascade} does not read: that line is asked of the sheet.
 */
class TheGreyNotesHaveOneRuleTest {

    @Test
    @DisplayName("una nota grigia sotto una carta, una sezione o un modulo è 13 con interlinea 1,5")
    void aNoteIsThirteen() throws Exception {
        Cascade css = Cascade.app();
        for (String parent : List.of("section.card", "form", "dialog")) {
            List<Cascade.El> note = Cascade.chain("html", "body", "main.app-shell", parent, "p.muted");
            assertThat(css.winner(note, "font-size", Cascade.Context.PHONE).value()).as(parent).isEqualTo("13px");
            assertThat(css.winner(note, "line-height", Cascade.Context.PHONE).value()).as(parent).isEqualTo("1.5");
        }
        List<Cascade.El> figure = Cascade.chain("html", "body", "main.app-shell", "section.card", "div", "p.muted");
        assertThat(css.winner(figure, "font-size", Cascade.Context.PHONE).value())
                .as("a grey figure inside a component is not a note").isEqualTo("14px");
    }

    @Test
    @DisplayName("una nota sta a 8 punti da quello che spiega, e la nota di Garmin a 16 sotto la tessera dell'allenamento")
    void aNoteKeepsItsDistance() throws Exception {
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(sheet).contains(":where(* + p.muted) { margin-top: 8px; }");
        List<Cascade.El> garmin = Cascade.chain("html", "body", "main.app-shell", "section.card.last-session", "p.muted.last-session-garmin");
        assertThat(Cascade.app().winner(garmin, "margin", Cascade.Context.PHONE).value())
                .as("«Usi un Garmin?» 16 under the last workout's card").isEqualTo("16px 4px 0");
    }
}
