package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 12/10, con il foglio «Condividi questo allenamento» e i due bordi segnati: <i>«toccando le sezioni laterali fuori
 * dal box non scorre niente ma solo lo sfondo nero. Siccome ora toccando la foto si muove quella, per scorrere si deve
 * toccare fuori dalla foto: voglio che anche toccando i bordi scorra tutta la scheda»</i>. I bordi erano lo sfondo del
 * dialogo, che non scorre: ora il dialogo è largo e alto quanto lo schermo, trasparente, e scorre lui; la carta è dentro.
 */
class TheShareSheetScrollsFromItsEdgesTest {

    private static final List<Cascade.El> SHEET = Cascade.chain("html", "body", "dialog.story-dialog[open]");

    private static String value(Cascade css, List<Cascade.El> el, String property) {
        Cascade.Winner winner = css.winner(el, property, Cascade.Context.PHONE);
        return winner == null ? null : winner.value();
    }

    @Test
    @DisplayName("il foglio è tutto lo schermo e scorre lui: i bordi ai lati della carta sono foglio, non sfondo")
    void theSheetIsTheWholeScreen() throws IOException {
        Cascade css = Cascade.app();

        assertThat(value(css, SHEET, "width")).isEqualTo("100vw");
        assertThat(value(css, SHEET, "height")).isEqualTo("100dvh");
        assertThat(value(css, SHEET, "max-height")).isEqualTo("none");
        assertThat(value(css, SHEET, "overflow-y")).isEqualTo("auto");
        assertThat(value(css, SHEET, "background")).isEqualTo("transparent");
    }

    @Test
    @DisplayName("la carta del foglio sta dentro, e ha lei il fondo, il bordo e la larghezza di prima")
    void theCardIsInside() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> card = new java.util.ArrayList<>(SHEET);
        card.add(Cascade.El.of("div.story-card"));

        assertThat(value(css, card, "background")).isEqualTo("var(--panel)");
        assertThat(value(css, card, "width")).isEqualTo("min(420px, 100%)");
        String sheet = Files.readString(Path.of("src/main/resources/templates/fragments/story.html"), StandardCharsets.UTF_8);
        assertThat(sheet).contains("<div class=\"story-card\">");
    }
}
