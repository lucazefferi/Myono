package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every place the application writes HTML it did not escape, and why each one is allowed.
 *
 * <p>This is the highest-severity mistake this codebase can make in one character. {@code th:text}
 * escapes; {@code th:utext} does not, and a model can be talked into emitting
 * {@code <img src=x onerror=…>} — often by repeating text that arrived in the athlete's own notes or
 * off a photograph they were sent. Rendered raw, it runs with the signed-in athlete's session.
 *
 * <p>The defence is {@code CoachReplyRenderer}: Markdown rendered server-side, then an allow-list
 * sanitiser that permits a dozen elements and <em>no attributes at all</em>, so there is no href, no
 * src, no onerror and no style to carry anything. The Content-Security-Policy is the second line,
 * not the first.
 *
 * <p>What has no test is the step between: a template author writing {@code th:utext} on a field
 * that never went through the sanitiser. That is one keystroke, it looks identical in review, and
 * nothing fails. So the list of permitted expressions is written down here, and anything else is a
 * build failure with the offending line printed.
 *
 * <p>Adding to the list is allowed and is meant to be uncomfortable: it means somebody has decided a
 * new field is safe to render raw, and the pull request will show them saying so.
 */
class UnescapedOutputTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /**
     * Every spelling Thymeleaf accepts for unescaped output, not just the one in use today:
     * {@code th:utext="…"}, {@code th:utext='…'}, {@code data-th-utext="…"} and the inline
     * {@code [(${…})]}. The old pattern needed the double quote, so the other three would have
     * passed unseen - a guard over an absence that fails open. Security audit of September 2026,
     * B-6. The inline form is captured with its braces so the allow-list compares like for like.
     */
    private static final Pattern UNESCAPED = Pattern.compile(
            "(?:data-)?th:utext=[\"']([^\"']*)[\"']|\\[\\((\\$\\{[^}]*\\})\\)\\]");

    /**
     * The only expressions allowed to skip escaping, each one sanitised where it is produced.
     *
     * <ul>
     *   <li>{@code boxAdvice.html()} — written by {@code DashboardCommentService} from
     *       {@code GymCoachReply.safeHtml()}.
     *   <li>{@code message.content()} — the chat, same source.
     *   <li>{@code exercise.aiFeedback()} and {@code workout.aiSummary()} — the tracker, stored by
     *       {@code WorkoutSessionService} from {@code reply.safeHtml()} and never written elsewhere.
     * </ul>
     *
     * <p>Every one of them traces back to {@code OneShotCoach}, which is the single call site of
     * {@code CoachReplyRenderer.toSafeHtml}. Nothing an athlete typed is on this list: their own text
     * is rendered with {@code th:text}, because a note is not a document.
     */
    private static final Set<String> SANITISED_AT_SOURCE = Set.of(
            "${boxAdvice.html()}",
            "${message.content()}",
            "${exercise.aiFeedback()}",
            "${workout.aiSummary()}");

    @Test
    @DisplayName("nothing is rendered unescaped except output the sanitiser produced")
    void everyUnescapedFieldIsSanitised() throws IOException {
        List<String> offenders = new ArrayList<>();

        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                String[] lines = Files.readString(file, StandardCharsets.UTF_8).split("\n");
                for (int i = 0; i < lines.length; i++) {
                    Matcher unescaped = UNESCAPED.matcher(lines[i]);
                    while (unescaped.find()) {
                        String expression = (unescaped.group(1) != null
                                ? unescaped.group(1) : unescaped.group(2)).strip();
                        if (!SANITISED_AT_SOURCE.contains(expression)) {
                            offenders.add(file.getFileName() + ":" + (i + 1) + "  " + expression);
                        }
                    }
                }
            }
        }

        assertThat(offenders)
                .as("th:utext on a field the sanitiser never saw is stored XSS: either render it "
                        + "with th:text, or put it through CoachReplyRenderer and add it to the list "
                        + "in this test with the reason")
                .isEmpty();
    }

    /**
     * And the list itself has to stay honest.
     *
     * <p>A permitted expression that no template uses any more is a name that has stopped meaning
     * anything, and the next person to add a field called {@code answer()} inherits permission
     * somebody granted for a different field years earlier.
     */
    @Test
    @DisplayName("every permitted expression is one a template still uses")
    void theAllowListHasNoLeftovers() throws IOException {
        StringBuilder allTemplates = new StringBuilder();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                allTemplates.append(Files.readString(file, StandardCharsets.UTF_8));
            }
        }

        String templates = allTemplates.toString();
        assertThat(SANITISED_AT_SOURCE)
                .allSatisfy(expression -> assertThat(templates)
                        .as("%s is permitted here but no template renders it any more", expression)
                        .contains("th:utext=\"" + expression + "\""));
    }
}
