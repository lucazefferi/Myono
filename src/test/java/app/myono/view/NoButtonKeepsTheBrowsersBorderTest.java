package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * No button is drawn with the browser's own border, grey and raised. «Trend» on a finished workout was, circled on the photo of an
 * Android phone (28/12): the rule of the commands under an exercise did not reach it, and nothing took away what a browser puts on a
 * button by itself. «Valuta questo allenamento» on the home had the same.
 */
class NoButtonKeepsTheBrowsersBorderTest {

    @Test
    @DisplayName("a button no rule has thought of has no border")
    void aBareButtonHasNone() throws IOException {
        List<El> bare = Cascade.chain("html", "body", "main.app-shell", "button");
        assertThat(Cascade.app().winner(bare, "border", Context.PHONE).value()).isEqualTo("0");
    }

    @Test
    @DisplayName("«Trend» of a finished workout has the thin line and the round corners of the other commands, in both styles")
    void trendIsACommandLikeTheOthers() throws IOException {
        Cascade css = Cascade.app();
        for (String html : List.of("html[data-style=galassia]", "html[data-style=bento]")) {
            List<El> trend = Cascade.chain(html, "body", "main.app-shell", "li.session-recap-row", "details",
                    "div.session-recap-tools", "button.session-tool.session-trend-entry");
            assertThat(css.winner(trend, "border", Context.PHONE).value()).as(html).isEqualTo("1px solid var(--line-soft)");
            assertThat(Cascade.px(css.winner(trend, "border-radius", Context.PHONE))).as(html).isEqualTo(12);
            assertThat(css.winner(trend, "background", Context.PHONE).value()).as(html).isEqualTo("none");
            assertThat(css.winner(trend, "color", Context.PHONE).value()).as(html).isEqualTo("var(--accent-text)");
            assertThat(Cascade.px(css.winner(trend, "min-height", Context.PHONE))).as(html).isGreaterThanOrEqualTo(44);
        }
    }
}
