package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.model.DashboardBox;

/**
 * Rules about the dashboard that live in templates rather than in any Java class.
 *
 * <p>The first is about money. Every box carries the coach's advice, and advice is a billed
 * completion. The dashboard is the page an athlete opens most, so the rule is that a comment is
 * written once a day per section: the block arrives already filled from storage, and only a block
 * with nothing for today asks for one — by POST, on load, exactly once. Two things here would break
 * that and neither is visible from a unit test of the service: an {@code hx-get}, which would let a
 * link or a prefetch spend a completion, and an ungated {@code hx-trigger="load"}, which would fire
 * again on the swap carrying the answer it just produced and bill on every turn of the loop.
 *
 * <p>The second is about length. The notes card used to render the entire memory — every note the
 * coach had ever written, each with its edit form — which on an account a few months old was most
 * of the page. It now shows one note and a count, and it is a link rather than a disclosure: the
 * full list is the subject of /memory. Nothing on it may expand again.
 */
class DashboardBoxesTest {

    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path COMMENT = Path.of("src/main/resources/templates/fragments/box-comment.html");
    private static final Path HERO = Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final List<Path> BOXES = List.of(
            HERO,
            DASHBOARD,
            Path.of("src/main/resources/templates/fragments/last-session.html"),
            Path.of("src/main/resources/templates/fragments/nutrition-card.html"),
            Path.of("src/main/resources/templates/fragments/plan-card.html"));

    /** The notes card, from its opening tag to its close. */
    private static final Pattern NOTES_CARD =
            Pattern.compile("<a class=\"card memory-card\".*?</a>", Pattern.DOTALL);

    @Test
    @DisplayName("the coach's comment is asked for by a POST, and only when there is none for today")
    void theCommentIsOnlyFetchedWhenItIsMissing() throws IOException {
        String fragment = read(COMMENT);

        assertThat(fragment).contains("hx-post");
        assertThat(fragment)
                .as("a GET must never be able to spend a completion")
                .doesNotContain("hx-get");
        // The load trigger is what fills a box that has no advice for today, and it must be gated
        // on exactly that. Ungated it fires on every swap of the block - including the one that
        // carries the answer it just produced, which is a loop that bills on every turn.
        assertThat(fragment).contains("hx-trigger=${boxCommentPending}");
        assertThat(fragment).contains("hx-post=${boxCommentPending}");
    }

    @Test
    @DisplayName("the ask line is one row of chat with the placeholder as its label")
    void theAskLineIsOneRow() throws IOException {
        String fragment = read(COMMENT);

        assertThat(fragment).contains("rows=\"1\"");
        assertThat(fragment).contains("data-autogrow=\"1\"");
        assertThat(fragment).contains("placeholder=#{dashboard.ask.placeholder}");
        assertThat(fragment)
                .as("it must submit without JavaScript too")
                .contains("method=\"post\"")
                .contains("type=\"submit\"");
    }

    @Test
    @DisplayName("one answer is shown, not the day's transcript, and it can be folded away")
    void oneExchangeIsShownAndFolds() throws IOException {
        String fragment = read(COMMENT);

        // Singular and conditional, never a loop. Drawing every question of the day grew the card
        // by about a hundred pixels each time one was asked, and after four the figures it exists
        // to comment on had scrolled off the screen.
        assertThat(fragment).contains("th:if=\"${boxExchange != null}\"");
        assertThat(fragment)
                .as("the day's questions must not be drawn as a list")
                .doesNotContain("boxExchanges");
        // A <details>, and one only because there IS an answer - so the control the athlete asked
        // for cannot appear before the reply.
        assertThat(fragment).contains("<details class=\"box-exchange\"");
        assertThat(fragment)
                .as("open by default: an answer you have to click to read is one you will not read")
                .containsPattern("class=\"box-exchange\"[^>]*open");
    }

    @Test
    @DisplayName("every commentable box calls the helper, and names a section that exists")
    void everyBoxNamesItself() throws IOException {
        Set<String> named = new LinkedHashSet<>();
        for (Path box : BOXES) {
            // forBoxNoAsk too: the hero uses the variant with no "Chiedi a Koræi" under it, since
            // the full coach card now sits directly below. It is the same comment either way, and a
            // box that names itself through that helper still names itself.
            Matcher call = Pattern.compile("box-comment :: forBox(?:NoAsk)?\\('([A-Z_]+)'\\)")
                    .matcher(read(box));
            while (call.find()) {
                named.add(call.group(1));
            }
        }
        // Every section in the enum has a card that shows it, and every card names a real section.
        // The helper is what makes that checkable: the locals used to be assembled by hand at each
        // call site, beside a th:replace that outranks th:with and therefore ran first, so every
        // box was handing the fragment a null section and the page would not render at all.
        assertThat(named).isEqualTo(Arrays.stream(DashboardBox.values())
                .map(Enum::name).collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    /**
     * The coach's reading of the week, under the ring.
     *
     * <p>This is a scope rule, and it is here because getting it wrong is invisible: the page still
     * renders, and it renders the generic fallback sentence for ever. {@code boxAdvice} is a local
     * that {@code box-comment :: forBox} defines for itself out of the model's map — inside the
     * hero it does not exist, so a condition asking it anything is quietly false and the fallback
     * always wins. The hero has to read the map, {@code boxComments}, by name.
     *
     * <p>And the two branches must be exact complements. Written as two independent expressions
     * they drifted apart once already; if they ever both say yes the athlete gets the paragraph and
     * the generic sentence together, and if both say no there is a ring with nothing under it.
     */
    @Test
    @DisplayName("the reading under the ring comes from the model's advice map, with one branch")
    void theReadingUnderTheRingReadsTheAdviceMap() throws IOException {
        String hero = read(HERO);

        assertThat(hero)
                .as("boxAdvice belongs to the fragment, not to the hero: it is null here")
                .doesNotContain("boxAdvice");
        assertThat(hero).contains("boxComments.get(loadBox)");
        // Pending counts as having something to say. Without it, the first paint of a dashboard
        // whose advice is being rewritten shows the fallback, and the fragment that would have
        // asked for the rewrite is not on the page to ask.
        assertThat(hero).contains("boxPending != null and boxPending.contains(loadBox)");

        assertThat(count(hero, "${hasLoadAdvice or loadAdvicePending}"))
                .as("one condition, used by the fragment's th:if and the fallback's th:unless")
                .isEqualTo(2);
        assertThat(hero).contains("th:unless=\"${hasLoadAdvice or loadAdvicePending}\"");
    }

    /**
     * The overall reading has no "Chiedi a Koræi" under it.
     *
     * <p>Davide asked for the full coach card directly below the ring and for the small ask that sat
     * there to go: two doors into the same conversation a hand's width apart, and the one that stays
     * is the one that looks like a door.
     *
     * <p>The condition reads the box and not a local passed in by the caller, and that is the whole
     * point of this test. The first version was a second fragment the hero used instead, which worked
     * on the first paint and not afterwards: the box rewrites itself through HTMX, and the controller
     * answering that request renders the fragment without the caller's locals — so the ask came back
     * the moment the comment did. A rule about a box has to travel with the box.
     */
    @Test
    @DisplayName("the overall reading carries no ask, however it was rendered")
    void theOverallReadingHasNoAsk() throws IOException {
        String fragment = read(COMMENT);

        assertThat(fragment).contains("<details class=\"box-ask-fold\" th:unless=\"${box.name() == 'LOAD'}\">");
        // No second fragment, and no local carrying the rule. Matched on the markup rather than on
        // the file: the comment above the condition explains why that approach was abandoned and
        // names it, and a test that forbids a word forbids writing down what went wrong.
        assertThat(fragment)
                .as("and no second fragment carrying the rule as a local")
                .doesNotContain("th:fragment=\"forBoxNoAsk")
                .doesNotContain("boxAskHidden=");
    }

    /**
     * What the overall reading carries instead: a line into the chat.
     *
     * <p>Davide, pointing at the space under that comment, asked for a question box there whose
     * question arrives in the chat <i>già inviata</i> — sent and answered, not sitting in the chat's
     * input to be sent a second time. So it posts to /chat/ask, the endpoint that asks the question
     * and redirects to the thread, rather than to the box's own endpoint, which answers in place.
     *
     * <p>That is not the control that was removed above and this is the distinction worth pinning:
     * the one that went was a second way to have the same conversation answered in the same card, a
     * hand's width from the coach card. This is the way into the conversation.
     *
     * <p>On the box for the reason the test above exists — a rule passed in as a local disappears the
     * moment HTMX re-renders the comment.
     */
    @Test
    @DisplayName("the overall reading carries a line that sends the question to the chat")
    void theOverallReadingLeadsToTheChat() throws IOException {
        String fragment = read(COMMENT);

        assertThat(fragment).contains("<form class=\"box-chat-ask\" th:if=\"${box.name() == 'LOAD'}\"");
        assertThat(fragment)
                .as("the endpoint that sends it, not the one that answers in the card")
                .contains("th:action=\"@{/chat/ask}\" method=\"post\"");
        assertThat(fragment)
                .as("a plain post: nothing is swapped here, the page is left")
                .doesNotContain("box-chat-ask\" th:hx-post");
        assertThat(read(Path.of("src/main/java/app/koraei/controller/ChatController.java")))
                .as("and that endpoint asks the question rather than pre-filling it")
                .contains("chat.ask(user.id(), latest, question, List.of())")
                .contains("return thread == null ? \"redirect:/chat\" : \"redirect:/chat/\" + thread;");
    }

    @Test
    @DisplayName("a long comment folds, a short one does not, and the control says what it does")
    void longCommentsFold() throws IOException {
        String fragment = read(COMMENT);

        // The fold used to be the LOAD box's alone, on the reasoning that the other four are three
        // sentences by their own prompt and would hide nothing. True in sentences, wrong in lines:
        // three sentences of Italian is five or six of them on a 390px screen, under every card.
        // Now the length decides, so a comment that already fits carries no control at all - an
        // "Espandi" that reveals nothing is worse than no control.
        assertThat(fragment).contains("${boxAdvice.isLong()} ? ' advice-fold' : ''");
        assertThat(fragment).contains("<details class=\"advice-more\" th:if=\"${boxAdvice.isLong()}\"");
        // Two labels, one shown at a time, both from the bundle - "Espandi" until it is open and
        // "Riduci" after.
        assertThat(fragment).contains("#{dashboard.comment.expand}");
        assertThat(fragment).contains("#{dashboard.comment.collapse}");
        assertThat(fragment)
                .as("the whole text stays in the DOM: the clamp is CSS, never a cut in Java")
                .contains("th:utext=\"${boxAdvice.html()}\"");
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

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static int count(String haystack, String needle) {
        int found = 0;
        for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + 1)) {
            found++;
        }
        return found;
    }
}
