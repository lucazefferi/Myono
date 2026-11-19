package app.myono.view;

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
     * B-6. The inline form is captured whole, whatever is inside: it saw only {@code [(${x})]}, and
     * {@code [(*{bio})]}, {@code [(#{key})]} or {@code [(${a} + ${b})]} went through (scan S-128).
     * And the HTML5 form is {@code data-th-utext}, with a hyphen: the pattern looked for
     * {@code data-th:utext}, which nobody writes, so the spelling this comment promised to catch
     * passed too - found by the test below the day it was written.
     */
    private static final Pattern UNESCAPED = Pattern.compile(
            "(?:data-th-|th:)utext=[\"']([^\"']*)[\"']|\\[\\((.*?)\\)\\]");

    /**
     * The only expressions allowed to skip escaping, each one sanitised where it is produced.
     *
     * <ul>
     *   <li>{@code boxAdvice.html()} — written by {@code DashboardCommentService} from
     *       {@code GymCoachReply.safeHtml()}.
     *   <li>{@code message.content()} — the chat, same source.
     *   <li>{@code pendingCard.lead()} and {@code pendingCard.tail()} — the same message, cut at the edges of its blocks
     *       around the proposal's first paragraph ({@code ProposalCards.placed}, 16/11): pieces of {@code message.content()},
     *       never anything else.
     *   <li>{@code workout.aiSummary()} — the tracker, stored by {@code WorkoutSessionService} from
     *       {@code reply.safeHtml()} and never written elsewhere. ({@code exercise.aiFeedback()} and
     *       {@code block.aiFeedback()}, the comments under each card, left with «Chiedi al coach» on 02/11.)
     *   <li>{@code morning.whyHtml()} — the morning check on the home (29/10, V183): the model's paragraph is
     *       {@code reply.safeHtml()} from {@code OneShotCoach}, stored as it came, and Java's fixed sentence is
     *       {@code HtmlUtils.htmlEscape} inside a {@code <p>} ({@code MorningCheck.fallback}).
     * </ul>
     *
     * <p>Every one of them traces back to {@code OneShotCoach}, which is the single call site of
     * {@code CoachReplyRenderer.toSafeHtml}. Nothing an athlete typed is on this list: their own text
     * is rendered with {@code th:text}, because a note is not a document.
     */
    private static final Set<String> SANITISED_AT_SOURCE = Set.of(
            "${boxAdvice.html()}",
            "${message.content()}",
            "${pendingCard.lead()}",
            "${pendingCard.tail()}",
            "${morning.whyHtml()}",
            "${workout.aiSummary()}",
            // La spiegazione di un referto (20/11): scritta da OneShotCoach, che la rende con CoachReplyRenderer prima di salvarla.
            "${report.explanation()}");

    @Test
    @DisplayName("nothing is rendered unescaped except output the sanitiser produced")
    void everyUnescapedFieldIsSanitised() throws IOException {
        List<String> offenders = new ArrayList<>();

        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                String[] lines = withoutComments(Files.readString(file, StandardCharsets.UTF_8))
                        .split("\n");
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
     * The writers that sanitise before storing still do. A fact about the source - the exact call -
     * which is what a source check is for: the fields are safe only because their
     * caller remembers {@code safeHtml()}. (Moved here from {@code UnescapedHtmlTest}, which guarded
     * the same list with the same weak pattern: two guards on one list is two lists that drift, S-128.)
     *
     * <p><b>Every call, not one</b> (scan, giro 3, S-184): the test used to look for the one right
     * call with {@code contains}, so a second writer that forgot {@code safeHtml()} passed green - and
     * a second writer did arrive, the withheld box ({@code BoxAdvice.WITHHELD}, a constant). Now each
     * call to the writers must pass either {@code reply.safeHtml()} or a constant named here. (The
     * comment under an exercise or a block, {@code recordFeedback}, went on 02/11.)
     */
    @Test
    @DisplayName("every call to the writers sanitised on write passes safe HTML")
    void theWritersStillSanitise() throws IOException {
        Pattern writer = Pattern.compile(
                "(comments\\.write\\(userId, box, day, |\\.recordSummary\\()([^,()]+(?:\\(\\))?)");
        List<String> unsafe = new ArrayList<>();
        int calls = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String[] lines = Files.readString(file, StandardCharsets.UTF_8).split("\n", -1);
                for (int i = 0; i < lines.length; i++) {
                    Matcher m = writer.matcher(lines[i]);
                    while (m.find()) {
                        calls++;
                        String argument = m.group(2).strip();
                        if (!SAFE_TO_WRITE.contains(argument)) {
                            unsafe.add(file.getFileName() + ":" + (i + 1) + "  " + argument);
                        }
                    }
                }
            }
        }
        assertThat(calls).as("the writers are still found: the pattern has not gone stale").isGreaterThanOrEqualTo(3);
        assertThat(unsafe)
                .as("pass reply.safeHtml() - or a constant with no markup from the model, named in"
                        + " SAFE_TO_WRITE with the reason")
                .isEmpty();
    }

    /** What may be written into a field the page renders with {@code th:utext}. */
    private static final Set<String> SAFE_TO_WRITE = Set.of(
            "reply.safeHtml()",
            // A fixed sentence of ours, written when the answer was withheld (S-105): no model text.
            "BoxAdvice.WITHHELD");

    /**
     * The chat sanitises on read, in {@code ChatHistoryService}: the net under the others,
     * because it covers every row already on disk, including one written by a path that did not
     * sanitise at the time.
     */
    @Test
    @DisplayName("the chat sanitises what it reads, not only what it writes")
    void theChatSanitisesOnRead() throws IOException {
        assertThat(read("src/main/java/app/myono/service/ChatHistoryService.java"))
                .contains("fromCoach ? renderer.toSafeHtml(message.getContent()) : message.getContent()");
    }

    /**
     * HTML comments out, their line breaks kept so a line number still points at the line. Half of
     * these templates explain why {@code th:utext} is used or avoided, and a comment is not rendered.
     */
    private static String withoutComments(String markup) {
        Matcher comment = Pattern.compile("(?s)<!--.*?-->").matcher(markup);
        StringBuilder kept = new StringBuilder();
        while (comment.find()) {
            comment.appendReplacement(kept, comment.group().replaceAll("[^\\n]", ""));
        }
        return comment.appendTail(kept).toString();
    }

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    /** The pattern catches every unescaped spelling, not only the one in use today (S-128). */
    @Test
    @DisplayName("the guard sees every spelling of unescaped output")
    void theGuardSeesEverySpelling() {
        for (String unescaped : List.of("<p>[(${note})]</p>", "<p>[(*{bio})]</p>",
                "<p>[(#{home.title})]</p>", "<p>[(${a} + ${b})]</p>", "<p th:utext=\"${x}\">",
                "<p th:utext='${x}'>", "<p data-th-utext=\"${x}\">")) {
            assertThat(UNESCAPED.matcher(unescaped).find()).as(unescaped).isTrue();
        }
        assertThat(UNESCAPED.matcher("<p>[[${note}]]</p>").find()).as("[[...]] escapes").isFalse();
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
