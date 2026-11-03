package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I titoletti del coach (Luca, 03/11: *«dovrebbero essere un titoletto del testo, in grassetto»*): il grassetto in testa a un
 * paragrafo ({@code strong.coach-head}, lo scrive {@code CoachReplyRenderer}) al peso dei titoli, nella chat e nei riquadri; il
 * resto del grassetto al peso del testo, come dal 31/10. Prima {@code .bubble-text strong} li metteva tutti a 400, e
 * «Risultato e obiettivo» si leggeva attaccato alla frase dopo.
 */
class ACoachHeadingIsBoldTest {

    @Test
    @DisplayName("il titoletto al peso dei titoli, nella chat e nei riquadri; il resto del grassetto al peso del testo")
    void theHeadingIsBold() throws IOException {
        Cascade css = Cascade.app();
        for (String box : new String[] {"div.bubble-text", "div.ai-feedback-body"}) {
            var head = Cascade.chain("html", "body", "main.app-shell", box, "p", "strong.coach-head");
            var word = Cascade.chain("html", "body", "main.app-shell", box, "p", "strong");
            assertThat(css.winner(head, "font-weight", Cascade.Context.PHONE).value()).as(box).isEqualTo("500");
            assertThat(css.winner(word, "font-weight", Cascade.Context.PHONE).value()).as(box).isEqualTo("400");
        }
    }
}
