package app.myono.view;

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

import app.myono.model.DashboardBox;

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
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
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
    @DisplayName("every commentable box calls the helper, and names a section that exists")
    void everyBoxNamesItself() throws IOException {
        Set<String> named = new LinkedHashSet<>();
        for (Path box : BOXES) {
            // forBoxNoAsk too: the hero uses the variant with no "Chiedi a Myono" under it, since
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
        // VOLUME e' un riquadro ritirato: la carta dei volumi settimanali e' uscita dalla home (e1b753f) e nessuna
        // carta lo nomina piu'. Resta nell'enumerazione perche' il suo id puo' essere scritto su righe salvate, e
        // perche' il servizio dei commenti lo conosce ancora: e' l'unico che puo' mancare, e solo lui.
        Set<String> retired = Set.of("VOLUME");
        assertThat(named).isEqualTo(Arrays.stream(DashboardBox.values())
                .map(Enum::name).filter(name -> !retired.contains(name))
                .collect(Collectors.toCollection(LinkedHashSet::new)));
        assertThat(named).as("e nessuna carta nomina un riquadro ritirato").doesNotContainAnyElementsOf(retired);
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
        // In attesa e senza niente di salvato la carta deve avere la frase di riserva E il riquadro che chiede la
        // riscrittura (17/11, «Il commento è sparito»): prima «in attesa» nascondeva la frase, e una richiesta
        // trattenuta lasciava la carta vuota. La condizione e' una, e i due rami si escludono su di lei.
        assertThat(hero).contains("boxPending != null and boxPending.contains(loadBox)");

        assertThat(count(hero, "${hasLoadAdvice}"))
                .as("one condition, used by the fragment's th:if and the fallback's th:unless")
                .isEqualTo(2);
        assertThat(hero).contains("th:unless=\"${hasLoadAdvice}\"");
        assertThat(hero).as("il riquadro in attesa resta nella pagina: e' lui che chiede la riscrittura")
                .contains("th:if=\"${loadAdvicePending}\"");
    }

    /**
     * One input on the whole home, and it is the one under the overall reading.
     *
     * <p>Four other boxes used to carry a fold that opened into a textarea and had the coach answer
     * inside the card. Counted with the coach card that sat under the hero, that made five ways to
     * talk to Myono on one page — which does not offer five things, it asks the athlete which one is
     * the right one every time they scroll.
     *
     * <p>Asserted on the fragment rather than on the page because a rule about a box has to travel
     * with the box. An earlier attempt put it in a local passed in by the caller and it worked on
     * the first paint only: the box rewrites itself through HTMX, and the controller answering that
     * request renders this fragment without the caller's locals, so the ask came back the moment
     * the comment did.
     */
    @Test
    @DisplayName("the four other boxes carry no ask of their own, however they were rendered")
    void onlyTheOverallReadingCarriesAnAsk() throws IOException {
        String fragment = read(COMMENT);

        // Matched on the markup, not on the words: the comment left where the folds were explains
        // why they went, and a test that forbids a word forbids writing down what went wrong.
        assertThat(fragment)
                .as("the per-box fold, its textarea and its send button")
                .doesNotContain("<details class=\"box-ask-fold\"")
                .doesNotContain("class=\"box-ask\"")
                .doesNotContain("@{'/dashboard/ask/'");
        assertThat(fragment)
                .as("and no second fragment carrying the rule as a local")
                .doesNotContain("th:fragment=\"forBoxNoAsk")
                .doesNotContain("boxAskHidden=");
        assertThat(count(fragment, "name=\"ask\""))
                .as("exactly one input on the fragment every box renders")
                .isEqualTo(1);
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

        // Dal 10/12 la riga c'è sotto la lettura di ogni carta, non solo di Oggi (DECISIONI 2026-12-10 (9)): la carta
        // risposta viaggia nel campo «box» qui sotto.
        assertThat(fragment).contains("<form class=\"box-chat-ask\"\n          th:action=");
        assertThat(fragment)
                .as("the endpoint that sends it, not the one that answers in the card")
                .contains("th:action=\"@{/chat/ask}\" method=\"post\"");
        assertThat(fragment)
                .as("a plain post: nothing is swapped here, the page is left")
                .doesNotContain("box-chat-ask\" th:hx-post");
        assertThat(fragment)
                .as("which card is being answered travels; the question itself does not")
                .contains("<input type=\"hidden\" name=\"box\" th:value=\"${box.name()}\">")
                .doesNotContain("name=\"question\"");
        // Che la domanda parta e non resti scritta nella casella e' ancora la regola - "deve
        // arrivare gia' inviata" - ma non e' piu' questo endpoint a mandarla: da qui si reindirizza
        // subito e la chiamata la fa la pagina della chat, cosi' l'attesa si vede invece di
        // congelare la home. Il fatto che parta da sola lo verificano, eseguendo il codice,
        // HomeAnswerOpensTheChatTest e PendingAskShowsUpTest; qui resta la meta' che questo file
        // puo' vedere, cioe' che la domanda viaggi e non venga pre-compilata da nessuna parte.
        assertThat(read(Path.of("src/main/java/app/myono/controller/ChatController.java")))
                .as("la domanda viaggia verso la chat invece di restare nella casella della home")
                .contains("redirect.addFlashAttribute(\"pendingAsk\", question)")
                .contains("history.mostRecentConversationId(user.id())");
        assertThat(read(Path.of("src/main/java/app/myono/controller/ChatController.java")))
                .as("the card's question is read from this athlete's own stored advice, not the form")
                .contains("comments.stored(userId).get(asking)")
                // Dal 10/12 una lettura senza domanda finale va in chat intera, come turno del coach (DECISIONI 2026-12-10 (9)).
                .contains(".map(advice -> advice.closingQuestion() != null ? advice.closingQuestion() : advice.plainText())");
        // The endpoint the four folds posted to, which nothing can reach now. An unreachable POST
        // that spends a completion is worse than no endpoint: it is billable surface with no
        // caller to explain it.
        assertThat(read(Path.of("src/main/java/app/myono/controller/DashboardCommentController.java")))
                .as("the per-box ask endpoint went with the folds")
                .doesNotContain("@PostMapping(\"/dashboard/ask/");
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
        // La proprieta', non la scrittura esatta: la classe si affianca adesso a quella che segna una
        // lettura superata, quindi la ternaria e' dentro le graffe invece che fuori. Quello che
        // questo test difende e' che sia la lunghezza a decidere la piega, non dove stiano le
        // parentesi.
        assertThat(fragment).containsPattern("boxAdvice\\.isLong\\(\\)\\s*\\?\\s*' advice-fold'\\s*:\\s*''");
        assertThat(fragment).contains("<details class=\"advice-more\" th:if=\"${boxAdvice.isLong()}\"");
        // Two labels, one shown at a time, both from the bundle - "Espandi" until it is open and
        // "Riduci" after.
        assertThat(fragment).contains("#{dashboard.comment.expand}");
        assertThat(fragment).contains("#{dashboard.comment.collapse}");
        assertThat(fragment)
                .as("the whole text stays in the DOM: the clamp is CSS, never a cut in Java")
                .contains("th:utext=\"${boxAdvice.html()}\"");
    }

    /**
     * Two rules about where the control to open the advice lives, and both were asked for looking
     * at the card.
     *
     * <p>"Leggi tutto spostalo dentro al box dei testi": it opens that message, so it belongs to
     * that message - in the box, on the bottom row, next to the hour that is the other thing
     * belonging to the sentence rather than to the page.
     *
     * <p>"Una volta espanso voglio che il box scrittura venga inglobato nel box del commento subito
     * sotto, mentre da ridotto deve rimanere come visibile subito sotto, fuori." Closed, the advice
     * is a summary and the line under it is a separate thing - you ask what you like. Open, the
     * advice ends with a question and the line is where THAT gets answered, so the two borders are
     * joined into one box. It is CSS alone: the document order already has the line under the
     * advice, and nothing is moved.
     */
    @Test
    @DisplayName("the control lives in the box, and open the ask line joins that box")
    void theControlIsInTheBoxAndTheAskLineJoinsIt() throws IOException {
        String fragment = read(COMMENT);
        String css = read(CSS);

        // Dentro al riquadro, sulla riga in fondo, prima dell'ora.
        int box = fragment.indexOf("<div class=\"ai-feedback-box\">");
        int foot = fragment.indexOf("<div class=\"ai-feedback-foot\">");
        int fold = fragment.indexOf("<details class=\"advice-more\"");
        int when = fragment.indexOf("class=\"box-advice-when muted\"");
        int ask = fragment.indexOf("<form class=\"box-chat-ask\"");
        assertThat(box).isLessThan(foot);
        assertThat(foot).isLessThan(fold);
        assertThat(fold).as("the control comes first, the hour is pushed right by the CSS")
                .isLessThan(when);
        assertThat(when).as("and the ask line stays outside the box, under it").isLessThan(ask);

        assertThat(css)
                .as("the hour goes right on its own, so a short comment with no fold still reads")
                .contains(".ai-feedback-foot > .box-advice-when { margin: 0 0 4px auto; }");
        assertThat(css)
                .as("open, the two borders are joined into one box")
                .contains(".box-comment.is-advice-open .ai-feedback-box {")
                .contains(".box-comment.is-advice-open .box-chat-ask {");
        assertThat(css)
                .as("and the clamp is released from the container they share")
                .contains(".box-comment.is-advice-open .advice-fold .ai-feedback-body > * { display: block; }");
        // La classe la mette app.js, e non un :has() del foglio: quello rifaceva lo stile di tutta la
        // Home a ogni fotogramma delle animazioni d'arrivo (01/10).
        assertThat(Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8))
                .contains("contenitore.classList.toggle('is-advice-open', piega.open);");
        assertThat(css).doesNotContain(".box-comment:has(");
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

    /**
     * The notes card sits low, and below it there is one line rather than a card.
     *
     * <p>An outside service's card used to close the page: a whole screen of last-sync, "sync now",
     * "disconnect" and "configure on their site". Connecting an account is a setup task done once, so
     * what is left here is a single line saying whether it is on, and /connections holds the rest.
     */
    @Test
    @DisplayName("the notes card sits at the bottom, after the schedule and before the sync line")
    void theNotesCardIsLastBeforeTheSyncs() throws IOException {
        String page = read(DASHBOARD);

        assertThat(page.indexOf("memory-card"))
                .isGreaterThan(page.indexOf("week-strip :: plans"))
                .isLessThan(page.indexOf("class=\"sync-line\""));
    }

    /**
     * Rispondere al coach si detta anche dalla casella (07/11, Luca, con la tastiera aperta sulla risposta al consiglio: «La
     * casella per rispondere ai consigli del coach deve sempre avere l'iconcina del microfono [...] se ho la tastiera aperta
     * il microfono non riesco a attivarlo»): con la tastiera su, il microfono della barra in basso è coperto. Il microfono
     * sta dentro alla casella, accanto al campo, come quello del pasto: il modulo «Dettare in una casella» di app.js detta
     * nel campo che il bottone ha accanto, quindi bottone e campo sono fratelli nello stesso contenitore. Sulla Home; in
     * fondo all'allenamento la riga non c'è più dal 02/12 (DA-FARE §118 C).
     */
    @Test
    @DisplayName("la riga che risponde al coach ha il microfono dentro alla casella, sulla home")
    void theAnswerCanBeDictated() throws IOException {
        for (Path where : List.of(COMMENT)) {
            String page = read(where).replaceAll("(?s)<!--.*?-->", "");
            int ask = page.indexOf("class=\"box-chat-ask\"");
            assertThat(ask).as("la riga in %s", where).isPositive();
            String row = page.substring(ask, page.indexOf("class=\"box-chat-ask-send\"", ask));
            assertThat(row).as("in %s", where)
                    .containsPattern("(?s)<span class=\"box-chat-field\">\\s*<input class=\"box-chat-ask-input\""
                            + "[^>]*>\\s*<button type=\"button\" class=\"box-chat-mic\" data-dictate hidden")
                    .contains("data-listening-label=#{chat.dictateStop}");
        }
        assertThat(read(Path.of("src/main/resources/static/css/app.css")))
                .contains(".box-chat-field .box-chat-mic")
                .contains(".box-chat-field.has-dictate .box-chat-ask-input");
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
