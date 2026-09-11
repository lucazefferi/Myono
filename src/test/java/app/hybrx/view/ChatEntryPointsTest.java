package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * How many ways there are into the chat from the home, and how the surviving one behaves.
 *
 * <p>The count is the subject. The dashboard had five: a card of three suggested questions with a
 * line to type a fourth, the line under the readiness comment, and an ask fold under each of the
 * other four boxes. Five identical inputs on one page do not offer five things — they ask the
 * athlete to work out which is the right one, which is a question the application should be
 * answering rather than posing.
 *
 * <p>Two doors are left and they are the two that mean something: the microphone in the bottom bar,
 * which is on every screen, and the single line under the coach's own reading of the week, which is
 * where "why?" actually occurs. That second one is Davide's, asked for by name — <i>una domanda che
 * arriva in chat già inviata</i> — and its markup is pinned in {@link DashboardBoxesTest}. What is
 * pinned here is the endpoint behind it, and the fact that the card is not coming back.
 */
class ChatEntryPointsTest {

    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/ChatController.java");
    private static final Path DASHBOARD_CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/DashboardController.java");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * The card is gone, and so is everything that only existed to draw it.
     *
     * <p>Removing the markup alone leaves rules styling nothing and a controller reading a
     * conversation for a value nobody prints — the kind of dead code that survives for a year
     * because it costs nothing visible.
     */
    @Test
    @DisplayName("the home carries no coach card: not its markup, not its rules")
    void theCardIsGone() throws IOException {
        assertThat(read(DASHBOARD))
                .as("three chips, an input and a button, a hand's width from four other inputs")
                .doesNotContain("coach-entry")
                .doesNotContain("coach-suggestions")
                .doesNotContain("coach-ask")
                .doesNotContain("coach-bubble")
                .doesNotContain("lastCoachLine");
        assertThat(read(DASHBOARD_CONTROLLER))
                .as("and the reads that fed it, or the work happens for nobody")
                .doesNotContain("lastCoachLine")
                .doesNotContain("ChatHistoryService");
        assertThat(read(CSS))
                .as("rules for markup that no longer exists style nothing")
                .doesNotContain(".coach-bubble")
                .doesNotContain(".coach-suggestions")
                .doesNotContain(".coach-ask-send");
    }

    /**
     * A POST, and the rule that makes it one.
     *
     * <p>The controls this replaced were links, and they were links for a reason worth keeping: a
     * browser follows a GET nobody asked for — a prefetch, a scanner, a restored tab — so a GET must
     * never be able to spend a billed call. Sending the question is allowed precisely because
     * somebody pressed something.
     */
    @Test
    @DisplayName("the endpoint is a POST and redirects to the thread it wrote into")
    void theEndpointIsAPostThatRedirects() throws IOException {
        String controller = read(CONTROLLER);

        assertThat(controller).contains("@PostMapping(\"/chat/ask\")");
        assertThat(controller)
                .as("redirect, so a refresh re-reads the thread instead of asking again")
                .contains("return latest == null ? \"redirect:/chat\" : \"redirect:/chat/\" + latest;");
        assertThat(controller)
                .as("it continues the conversation rather than starting one per question")
                .contains("history.mostRecentConversationId(user.id())");
    }

    /**
     * An empty send costs nothing.
     *
     * <p>The input has no {@code required} attribute — deliberately, elsewhere in this application,
     * because native validation bubbles are not how errors are shown here — so a stray press with
     * an empty box reaches the server. It must not reach the model.
     */
    @Test
    @DisplayName("an empty question opens the chat without asking anything")
    void anEmptyQuestionIsNotSent() throws IOException {
        assertThat(read(CONTROLLER))
                .containsPattern("if \\(question\\.isEmpty\\(\\)\\) \\{\\s*//[^\\n]*\\n\\s*return \"redirect:/chat\";");
    }

    /**
     * A failure is explained where the athlete is looking.
     *
     * <p>It used to be a flash attribute carried across this endpoint's redirect, because the model
     * was called here and the answer arrived before the page did. It is not called here any more:
     * the chat page fires the question on load, so a provider failure now happens inside
     * {@code /chat/messages} and is rendered into the thread that is already on screen — closer to
     * the athlete than a flash, and without a redirect in between for it to survive.
     *
     * <p>What must not happen is the failure going nowhere. That is what this checks.
     */
    @Test
    @DisplayName("a provider failure is rendered into the thread that asked")
    void theFailureIsCarriedAcross() throws IOException {
        assertThat(read(CONTROLLER))
                .as("the thread comes back carrying it, on every outcome of the send")
                .contains("model.addAttribute(\"errorKey\", reply.messageKey())");
    }
}
