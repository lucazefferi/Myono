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
 * Nothing in the application's stylesheets blurs what is behind it.
 *
 * <p>Reported on 29/09 from an Android phone: the home <i>«lagga ed è un po' scattosa, come se
 * avesse pochi fps»</i>. The cause was {@code backdrop-filter}: the two bars had a 14 and a 16 pixel
 * blur, and every tile of the bento — about thirty on the home — a blur of a pixel and a half that
 * nobody could see. Each of them is a compositor layer that re-reads and re-blurs whatever scrolls
 * under it on every frame, whatever the radius. Measured in headless Chromium at phone size and
 * scale (docs/DECISIONI.md, 29/09): 2,8 ms of GPU drawing per frame with the blurs, 0,4 without;
 * a phone GPU is a good ten times slower than that one, and there the same work overruns the frame.
 *
 * <p>So the property is out of the sheets the layout loads on every screen, and this keeps it out.
 *
 * <p><b>One written exception, since 02/12: the bottom bar itself</b> ({@code .bottom-bar}, and the lens of
 * {@code .has-liquid-glass .bottom-bar}; DA-FARE §117 B, Luca: «la barra Liquid Glass solo quella che la contiene», then
 * «Sfocatura vera» seen the measurement, then «Anziché sfocatura metti effetto distorsione Liquid Glass»). On the bar and not
 * on its {@code ::before}: the bar has a view-transition-name, which makes it a backdrop root, and a descendant of it sees
 * nothing behind. One blur on one
 * fixed surface, measured the same way: about 1,3 ms per frame with the lens or the blur, 0,5-0,9 without
 * (DECISIONI 2026-12-02 (6)). <b>And since 28/12 the two panes behind the capsules of Vetro</b> ({@code .bar-glass}, «Rimetti
 * effetto vetro con distorsione dietro»): there the bar itself has none, so it is still one bar of glass on the screen, measured
 * at half a millisecond a frame. Only there:
 * every other rule, the tiles and the actions bar included, stays without.
 * The landing page has its own sheet and is not covered: it is one screen with a bar over a static
 * hero, and it is not the page that was reported.
 *
 * <p>A source scan, because the fact is about the source — a property that must not appear — and
 * comments are stripped first, since the comments explaining the absence are the one place the
 * word has to appear (src/test/CLAUDE.md).
 */
class NothingBlursWhatIsBehindItTest {

    /** The sheets {@code layout.html} loads on every screen of the application. */
    private static final List<Path> SHEETS = List.of(
            Path.of("src/main/resources/static/css/app.css"),
            Path.of("src/main/resources/static/css/checkin.css"),
            Path.of("src/main/resources/static/css/footer.css"));

    @Test
    @DisplayName("no rule in the application's stylesheets uses backdrop-filter, but the face of the bottom bar")
    void noBackdropFilterAnywhere() throws IOException {
        for (Path sheet : SHEETS) {
            String rules = withoutComments(Files.readString(sheet, StandardCharsets.UTF_8).replace("\r\n", "\n"));
            String bar = "";
            if (sheet.endsWith("app.css")) {
                bar = rule(rules, "\n.bottom-bar {") + rule(rules, "\n.has-liquid-glass .bottom-bar {");
                assertThat(bar).as("the written exception: the bottom bar is real glass (Luca, 02/12: «Sfocatura vera», then"
                        + " «effetto distorsione Liquid Glass»)").contains("backdrop-filter: var(--bar-behind, blur(")
                        .contains("backdrop-filter: var(--bar-behind, url(#vetro-liquido)");
                assertThat(rules).as("in Vetro the panes of the capsules take the place of the glass of the whole bar")
                        .contains("  --bar-behind: none;");
                String panes = rule(rules, "\n.bar-glass {") + rule(rules, "\n.has-liquid-glass .bar-glass {");
                assertThat(panes).contains("backdrop-filter: blur(").contains("backdrop-filter: url(#vetro-capsula)");
                bar += panes;
            }
            String others = rules;
            for (String one : bar.split("(?<=\\n})")) {
                others = others.replace(one, "");
            }
            assertThat(others)
                    .as(sheet + ": a backdrop-filter is a layer re-blurred on every scrolled frame,"
                            + " and on a phone it is the difference between 60 fps and a stutter")
                    .doesNotContain("backdrop-filter");
        }
    }

    private static String rule(String css, String head) {
        int from = css.indexOf(head);
        assertThat(from).as(head.trim()).isNotNegative();
        return css.substring(from, css.indexOf("\n}", from) + 2);
    }

    private static String withoutComments(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
