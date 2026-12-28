package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.view.Cascade.Context;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Davide, 28/12, on a finished workout: «Scheda nera con bordo colorato». The coach's summary, with «Quanto hai spinto?» above
 * it, wears the card of «Myono dice» in each style. While the coach is still writing it stays the full screen of the wait.
 */
class TheCoachsSummaryIsTheDarkCardTest {

    private static final String WAIT = ":root .session-comment-card:has(.ai-summary-box.is-asking) {";

    /** The sheet as a finished summary meets it: the rule of the wait asks what is inside the card, which a chain cannot say. */
    private static Cascade withoutTheWait() throws IOException {
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css")).replace("\r\n", "\n");
        int from = sheet.indexOf(WAIT);
        assertThat(from).as("la regola dell'attesa").isPositive();
        return Cascade.ofText(sheet.substring(0, from) + sheet.substring(sheet.indexOf('}', from) + 1));
    }

    private static List<Cascade.El> summary(String style) {
        return Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell", "div#workout-tracker",
                "div.card.effort-card.session-comment-card");
    }

    private static String value(Cascade css, List<Cascade.El> chain, String property) {
        Cascade.Winner won = css.winner(chain, property, Context.PHONE);
        return won == null ? null : won.value().replaceAll("\\s+", " ");
    }

    @Test
    @DisplayName("in Vetro il riepilogo del coach è la carta nera con il bordo dall'accento al dettaglio, la stessa di «Myono dice»")
    void inVetroItIsTheBlackCard() throws IOException {
        Cascade css = withoutTheWait();
        List<Cascade.El> says = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell", "div#sezione-oggi",
                "div#comment-load.box-comment", "div.ai-feedback");
        for (String property : List.of("background", "border", "border-radius", "box-shadow")) {
            assertThat(value(css, summary("galassia"), property)).as(property).isNotNull().isEqualTo(value(css, says, property));
        }
        assertThat(value(css, summary("galassia"), "background")).isEqualTo("var(--dark-box) padding-box, var(--dark-box-lit) border-box");
    }

    @Test
    @DisplayName("in Bento ha la faccia di «Myono dice», senza l'alone, che è della Home")
    void inBentoItIsTheSameFace() throws IOException {
        Cascade css = withoutTheWait();
        List<Cascade.El> says = Cascade.chain("html[data-style=bento]", "body", "main.app-shell", "div.box-comment",
                "div.ai-feedback-box");
        for (String property : List.of("background", "border", "color")) {
            assertThat(value(css, summary("bento"), property)).as(property).isNotNull().isEqualTo(value(css, says, property));
        }
        assertThat(value(css, summary("bento"), "background")).contains("linear-gradient(to top right, var(--accent-2), var(--accent)) border-box");
        assertThat(value(css, summary("bento"), "box-shadow")).doesNotContain("--neon-under");
    }

    @Test
    @DisplayName("mentre il coach scrive la carta resta la schermata intera dell'attesa: la sua regola pesa di più")
    void theWaitStaysAFullScreen() throws IOException {
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css")).replace("\r\n", "\n");
        int from = sheet.indexOf(WAIT);
        String wait = sheet.substring(from, sheet.indexOf('}', from));
        assertThat(wait).contains("position: fixed").contains("border: 0;").contains("border-radius: 0;").contains("background: var(--bg);")
                .contains("box-shadow: none;");
        // The class inside :has() counts too: 0,4,0 for the wait against 0,3,0 of a style's card, wherever they are written.
        for (String style : List.of("galassia", "bento")) {
            assertThat(sheet).as("la carta in %s non pesa più di così", style)
                    .containsPattern("(?m)^:root\\[data-style=\"" + style + "\"] \\.session-comment-card[ ,{]")
                    .doesNotContainPattern(":root\\[data-style=\"" + style + "\"] [^{},]+ \\.session-comment-card\\s*[,{]");
        }
    }
}
