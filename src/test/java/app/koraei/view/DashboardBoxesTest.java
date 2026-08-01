package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Two rules about the dashboard that live in templates rather than in any Java class.
 *
 * <p>The first is about money. Every box carries a "what do you make of this?" button, and the
 * comment it produces is a billed completion. The dashboard is the page an athlete opens most, so
 * a comment that generated itself on render would spend four completions per visit — a handful of
 * visits a day and a free account is exhausted before the athlete has asked anything. The rule is
 * therefore that the fragment never fetches: it displays what is already stored, and only a POST
 * asks. That is enforced here by reading the markup, because "nobody added an hx-get" is not a
 * property any unit test of the service can see.
 *
 * <p>The second is about length. The notes card used to render the entire memory — every note the
 * coach had ever written, each with its edit form — which on an account a few months old was most
 * of the page. It now shows one note and a count, and it is a link rather than a disclosure: the
 * full list is the subject of /memory. Nothing on it may expand again.
 */
class DashboardBoxesTest {

    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path COMMENT = Path.of("src/main/resources/templates/fragments/box-comment.html");
    private static final List<Path> BOXES = List.of(
            DASHBOARD,
            Path.of("src/main/resources/templates/fragments/readiness-hero.html"),
            Path.of("src/main/resources/templates/fragments/nutrition-card.html"),
            Path.of("src/main/resources/templates/fragments/plan-card.html"));

    /** The notes card, from its opening tag to its close. */
    private static final Pattern NOTES_CARD =
            Pattern.compile("<a class=\"card memory-card\".*?</a>", Pattern.DOTALL);

    @Test
    @DisplayName("the coach's comment is only ever asked for by a POST, never fetched on render")
    void theCommentIsNeverFetchedOnRender() throws IOException {
        String fragment = read(COMMENT);

        assertThat(fragment).contains("hx-post");
        assertThat(fragment)
                .as("an hx-get or hx-trigger=load here would bill every athlete for opening the page")
                .doesNotContain("hx-get")
                .doesNotContain("hx-trigger");
    }

    @Test
    @DisplayName("every box passes its own identity to the shared comment fragment")
    void everyBoxNamesItself() throws IOException {
        for (Path box : BOXES) {
            String markup = read(box);
            if (!markup.contains("fragments/box-comment")) {
                continue;
            }
            // th:replace outranks th:with, so locals set on the same tag are assigned after the
            // fragment has already been pulled in and it sees a null box. The wrapping block is
            // the fix, and this is the assertion that keeps it wrapped.
            assertThat(commentCalls(markup))
                    .as("%s must set box on a wrapping element, not beside th:replace", box)
                    .allMatch(call -> !call.contains("th:with"));
        }
    }

    @Test
    @DisplayName("the notes card shows one note, counts the rest, and links out")
    void theNotesCardIsOneNoteAndALink() throws IOException {
        Matcher card = NOTES_CARD.matcher(read(DASHBOARD));
        assertThat(card.find()).as("the dashboard has a notes card").isTrue();
        String markup = card.group();

        assertThat(markup).contains("newestNote");
        assertThat(markup).contains("memory.recent.more");
        assertThat(markup).contains("@{/memory}");
        assertThat(markup)
                .as("nothing on this card expands: it is a link to the full list")
                .doesNotContain("<details")
                .doesNotContain("th:each");
        assertThat(markup)
                .as("and it carries no AI comment of its own")
                .doesNotContain("box-comment");
    }

    @Test
    @DisplayName("the notes card sits at the bottom, after the schedule and before the syncs")
    void theNotesCardIsLastBeforeTheSyncs() throws IOException {
        String page = read(DASHBOARD);

        assertThat(page.indexOf("memory-card"))
                .isGreaterThan(page.indexOf("plan-card :: planCard"))
                .isLessThan(page.indexOf("strava-card :: stravaCard"));
    }

    /** Each element that pulls in the comment fragment, with its attributes. */
    private static List<String> commentCalls(String markup) {
        Matcher m = Pattern.compile("<div[^>]*fragments/box-comment[^>]*>").matcher(markup);
        return m.results().map(MatchResult -> MatchResult.group()).toList();
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
