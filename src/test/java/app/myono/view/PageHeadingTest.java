package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A page says what it is, once.
 *
 * <p>Every signed-in page used to open with the wordmark at up to 58px, six centimetres under the same
 * wordmark in the top bar: the product's name said twice before the page said what it was once, on a
 * screen 844px tall. The dashboard and the chat had already dropped it, each with the reasoning written
 * beside them; this is the rest of the application catching up.
 *
 * <p>What replaced it costs nothing: the card's own heading, promoted from {@code h2} to the page's
 * {@code h1}. Same size, same place, a different tag — so a screen reader is told where it is instead of
 * which product it is, and the page keeps exactly one h1.
 *
 * <p>The sign-in and registration pages keep the wordmark, and so do the error pages - but these only for
 * whoever has not signed in: with the access made the bar is there, with the mark in it, and the big one
 * was a double (taglio 9, D1, 27/09). So an error page holds two {@code h1} in its source, the wordmark
 * for the anonymous and the title for the athlete, and renders one: that is counted on the rendered page,
 * signed in and not, by {@code AnErrorPageWearsTheAthletesLookTest}.
 */
class PageHeadingTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** Where the wordmark still belongs: the front door, and the pages shown without a bar. */
    private static final List<String> KEEPS_THE_WORDMARK =
            List.of("auth/login.html", "auth/register.html",
                    // the three error pages carry it through their one fragment (taglio 9, 27/09), and
                    // only for whoever is signed out: TheErrorPagesReadLikeTheMockTest renders both
                    "fragments/error-page.html");

    @Test
    @DisplayName("no signed-in page repeats the wordmark that is already in the bar")
    void theWordmarkIsSaidOnce() throws IOException {
        List<String> repeats = new ArrayList<>();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
                String relative = TEMPLATES.relativize(file).toString().replace('\\', '/');
                if (KEEPS_THE_WORDMARK.contains(relative)) {
                    continue;
                }
                String html = withoutComments(Files.readString(file, StandardCharsets.UTF_8));
                if (html.contains("class=\"brand\"")) {
                    repeats.add(relative);
                }
            }
        }
        assertThat(repeats)
                .as("the top bar already carries the mark on every one of these pages")
                .isEmpty();
    }

    /**
     * And every page still has a heading — exactly one.
     *
     * <p>Removing the wordmark removed an {@code h1}. A page with none is a page a screen reader cannot
     * announce; a page with two is a page where the second one is lying about being the title.
     */
    @Test
    @DisplayName("every page that had a heading still has exactly one")
    void everyPageHasOneHeading() throws IOException {
        Pattern h1 = Pattern.compile("<h1[\\s>]");
        List<String> wrong = new ArrayList<>();

        // Which fragments carry a heading of their own, discovered rather than listed: the dashboard's
        // is in the readiness hero, the builder's and the tracker's are in theirs, and a page that
        // includes one of those is not missing a heading. Listing them by hand was the first version of
        // this test and it failed on the dashboard, which is the page the whole idea came from.
        List<String> fragmentsWithAHeading = new ArrayList<>();
        try (Stream<Path> files = Files.walk(TEMPLATES.resolve("fragments"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
                if (h1.matcher(withoutComments(Files.readString(file, StandardCharsets.UTF_8))).find()) {
                    String name = file.getFileName().toString();
                    fragmentsWithAHeading.add("fragments/" + name.substring(0, name.length() - 5));
                }
            }
        }
        assertThat(fragmentsWithAHeading).as("some fragment carries a heading, or this test proves nothing")
                .isNotEmpty();

        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
                String relative = TEMPLATES.relativize(file).toString().replace('\\', '/');
                // Fragments are pieces of a page, and the page that includes one owns the heading.
                if (relative.startsWith("fragments/") || relative.equals("layout.html")) {
                    continue;
                }
                // The error pages choose their h1 by who is looking: counted rendered, see the javadoc.
                if (relative.startsWith("error/")) {
                    continue;
                }
                String html = withoutComments(Files.readString(file, StandardCharsets.UTF_8));
                Matcher m = h1.matcher(html);
                int count = 0;
                while (m.find()) {
                    count++;
                }
                boolean fromFragment = fragmentsWithAHeading.stream().anyMatch(html::contains);
                if (count > 1 || (count == 0 && !fromFragment)) {
                    wrong.add(relative + " has " + count);
                }
            }
        }
        assertThat(wrong).as("one h1 a page: the page's own title").isEmpty();
    }

    /**
     * The promoted heading is styled like the h2 it replaced, so nothing on screen moves.
     *
     * <p>Asserted as the two selectors sharing one declaration block, not as a particular size: the
     * scale is a design decision that moves — it has already moved once, when every heading came
     * down from the extreme weight of the face — and pinning the number here would make a restyling
     * fail a test about a different thing entirely. What must not change is that the promoted title
     * and the heading it replaced are the same rule.
     */
    @Test
    @DisplayName("the page title is sized like the card heading it was promoted from")
    void nothingMoves() throws IOException {
        String css = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);

        int rule = css.indexOf(".card h1.page-title,\n.card h2 {");
        assertThat(rule).as("the two are declared together, in one rule").isGreaterThan(0);
        assertThat(css.substring(rule, css.indexOf("}", rule)))
                .as("and that rule is the one that sizes them")
                .contains("font-size:");
    }

    private static String withoutComments(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "");
    }
}
