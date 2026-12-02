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

    /**
     * Le emoji sono emoji (02/12, la notifica su iPhone diceva «&#x1f44b;»): il filtro dell'HTML le scrive come codici numerici,
     * e il testo della notifica li riporta ai caratteri; un «&amp;#x1f44b;» scritto davvero resta com'è.
     */
    @Test
    @DisplayName("le emoji e i caratteri scritti come codici numerici tornano caratteri")
    void theEmojiAreEmoji() {
        assertThat(PushText.of("<p>Buongiorno Davide &#x1f44b; &#128170; pi&#249; forte</p>"))
                .isEqualTo("Buongiorno Davide \uD83D\uDC4B \uD83D\uDCAA più forte.");
        assertThat(PushText.of("<p>Scrivi &amp;#x1f44b; così</p>")).isEqualTo("Scrivi &#x1f44b; così.");
    }
}
