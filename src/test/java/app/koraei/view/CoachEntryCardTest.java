package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The way into the chat from the dashboard: three questions, a line to type a fourth, and nothing
 * else.
 *
 * <p>Reported from a screenshot with two complaints in it, and they turn out to be the same
 * complaint. The card printed the last thing the coach had said, and tapping anything on it did not
 * ask the question — it carried the words to /chat and left them in the input for the athlete to
 * send again. So the one line of coaching on the card was old, and the control that looked like it
 * would replace that line did not.
 */
class CoachEntryCardTest {

    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/koraei/controller/ChatController.java");
    private static final Path DASHBOARD_CONTROLLER =
            Path.of("src/main/java/app/koraei/controller/DashboardController.java");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * The stale line is gone, and so is everything that fed it.
     *
     * <p>Removing the markup alone would leave the controller reading a conversation and its
     * newest coach message on every dashboard render, for a value nothing prints — which is the
     * kind of dead code that survives for a year because it costs nothing visible.
     */
    @Test
    @DisplayName("the card no longer prints the last thing the coach said")
    void theStaleBubbleIsGone() throws IOException {
        assertThat(read(DASHBOARD))
                .as("a reply torn out of its question, never rewritten, at the top of the dashboard")
                .doesNotContain("coach-bubble")
                .doesNotContain("lastCoachLine");
        assertThat(read(DASHBOARD_CONTROLLER))
                .as("and the read that produced it, or the work happens for nobody")
                .doesNotContain("lastCoachLine")
                .doesNotContain("ChatHistoryService");
        assertThat(read(CSS))
                .as("with its rules, which style nothing once the markup is gone")
                .doesNotContain(".coach-bubble");
    }

    /**
     * Both controls send. That is the whole change.
     *
     * <p>Each is its own form, and that is not tidiness: they both send a field called {@code ask},
     * so a suggestion pressed with something half-typed beside it would submit two values, and
     * which one arrived would depend on how the browser serialises a form.
     */
    @Test
    @DisplayName("the suggestions and the typed question both post the question")
    void bothControlsSend() throws IOException {
        String page = read(DASHBOARD);

        assertThat(page)
                .as("the suggestions were links that only pre-filled the chat's input")
                .doesNotContain("@{/chat(ask=")
                .containsPattern("class=\"coach-suggestions\"[^>]*action=\"@\\{/chat/ask\\}\"[^>]*method=\"post\"");
        assertThat(page)
                .containsPattern("class=\"coach-ask\"[^>]*action=\"@\\{/chat/ask\\}\"[^>]*method=\"post\"");
        assertThat(page)
                .as("three of them, each carrying its own question as the submitted value")
                .contains("name=\"ask\" th:value=\"#{chat.suggestion1}\"")
                .contains("name=\"ask\" th:value=\"#{chat.suggestion3}\"");
    }

    /**
     * A POST, and the rule that makes it one.
     *
     * <p>The links this replaces were links for a reason worth keeping: a browser follows a GET
     * nobody asked for — a prefetch, a scanner, a restored tab — so a GET must never be able to
     * spend a billed call. Sending the question is allowed precisely because somebody pressed
     * something.
     */
    @Test
    @DisplayName("the endpoint is a POST and redirects to the thread it wrote into")
    void theEndpointIsAPostThatRedirects() throws IOException {
        String controller = read(CONTROLLER);

        assertThat(controller).contains("@PostMapping(\"/chat/ask\")");
        assertThat(controller)
                .as("redirect, so a refresh re-reads the answer instead of asking again")
                .contains("return thread == null ? \"redirect:/chat\" : \"redirect:/chat/\" + thread;");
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
     * A failure is explained on the page the athlete lands on.
     *
     * <p>A redirect drops the model, so without this the athlete arrives at their own question and
     * silence — which reads as the application having lost it.
     */
    @Test
    @DisplayName("a provider failure survives the redirect")
    void theFailureIsCarriedAcross() throws IOException {
        assertThat(read(CONTROLLER))
                .contains("redirect.addFlashAttribute(\"errorKey\", reply.messageKey())");
    }
}
