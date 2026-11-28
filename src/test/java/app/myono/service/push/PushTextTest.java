package app.myono.service.push;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Il testo di una notifica (27/11): le prime righe come testo, mai una parola tagliata, e il titolo «Myono». */
class PushTextTest {

    @Test
    @DisplayName("un messaggio corto passa intero, come testo")
    void aShortMessageIsWhole() {
        assertThat(PushText.of("<p>Ottima corsa, <strong>riposa</strong> domani.</p>"))
                .isEqualTo("Ottima corsa, riposa domani.");
    }

    @Test
    @DisplayName("un messaggio lungo si ferma prima dei 180 caratteri, su una parola intera, con i puntini")
    void aLongMessageStopsOnAWord() {
        String text = PushText.of("<p>" + "allenamento ".repeat(40) + "</p>");
        assertThat(text).hasSizeLessThanOrEqualTo(PushText.MOST).endsWith("…");
        assertThat(text.substring(0, text.length() - 1)).endsWith("allenamento");
    }

    @Test
    @DisplayName("una tabella non finisce nella notifica")
    void aTableStaysOut() {
        assertThat(PushText.of("<p>Ecco i passi:</p><table><tr><td>5:10</td></tr></table>")).doesNotContain("5:10");
    }

    @Test
    @DisplayName("il titolo è Myono, non il coach (Davide, 27/11)")
    void theTitleIsMyono() {
        assertThat(PushText.TITLE).isEqualTo("Myono");
    }
}
