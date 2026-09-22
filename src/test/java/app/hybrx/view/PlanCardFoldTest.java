package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The gym schedules card is closed when the page loads.
 *
 * <p>Even reduced to titles it was five schedule rows, a history link, a "see all" link and the
 * coach's paragraph, between the week's training and everything below it. Davide asked for it
 * compressed with an expander, as the sessions above it already are.
 *
 * <p>The heading stays outside the fold on purpose: a card whose title disappears when it closes is
 * a card the athlete cannot find again.
 */
class PlanCardFoldTest {

    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/plan-card.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("the body is folded, and closed by default")
    void theCardOpensOnATap() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("<details class=\"card-fold card-fold-bare\" data-remember=");
        assertThat(card)
                .as("no open attribute: closed is the state the page loads in, unless the athlete"
                        + " left it open and the browser remembers")
                .doesNotContain("data-remember=\"plans\" open");
        assertThat(card)
                .as("il comando ha un nome anche senza testo: e' una freccia sola")
                .contains("<summary th:attr=\"aria-label=#{plan.expand}\">");
        assertThat(card)
                .as("le due parole ESPANDI/RIDUCI non ci sono piu': \"togli la scritta espandi e"
                        + " allinea il simbolo al titolo\". Un <summary> dice da se' se e' aperto,"
                        + " e la freccia gira")
                .doesNotContain("card-fold-open")
                .doesNotContain("card-fold-close");
    }

    /** The title and its "?" stay visible, so a closed card still says what it is. */
    @Test
    @DisplayName("the heading is outside the fold")
    void theHeadingStaysVisible() throws IOException {
        String card = read(CARD);

        assertThat(card.indexOf("#{plan.heading}"))
                .as("the heading is printed before the fold opens")
                .isLessThan(card.indexOf("<details class=\"card-fold card-fold-bare\""));
    }

    /** Everything that made the card long is inside it, the coach's paragraph included. */
    @Test
    @DisplayName("the schedules and the comment are both folded away")
    void theLongPartsAreInside() throws IOException {
        String card = read(CARD);
        int fold = card.indexOf("<details class=\"card-fold card-fold-bare\"");
        int close = card.lastIndexOf("</details>");

        assertThat(card.indexOf("class=\"plan-list\"")).isBetween(fold, close);
        assertThat(card.indexOf("box-comment :: forBox('PLANS')")).isBetween(fold, close);
    }

    /**
     * One control, one set of rules.
     *
     * <p>The chevron, the 44px row and the uppercase label are the application's one answer to
     * "there is more inside", and .card-fold is where they are declared. It used to share the
     * declaration with .session-detail, the fold over a single session's figures; that one went
     * when the last-session card stopped folding the workout it is named after, and the mark it
     * left behind — .session-detail-mark — is still the shared glyph, used here and by three other
     * folds.
     */
    @Test
    @DisplayName("it is styled by the shared disclosure rules, not a second copy of them")
    void thereIsOneChevron() throws IOException {
        String css = read(CSS);

        // Le cinque famiglie di pieghe hanno una regola sola, quindi la si cerca per il selettore
        // raggruppato invece che per quello della sola .card-fold: "gli espandi devono avere tutti
        // questo stile", e un controllo che compare in cinque punti con cinque regole diverge al
        // primo che se ne tocca una.
        assertThat(css).contains(".card-fold > summary,\n.advice-more > summary,");
        assertThat(css).contains(".card-fold[open] > summary .session-detail-mark");
        assertThat(read(CARD))
                .as("and the markup asks for that chevron, not a new one")
                .contains("class=\"session-detail-mark\"");
    }

    /**
     * The folds that are not an "expand", and read as a heading.
     *
     * <p>The goals page folds an entire card, so its summary carries the section's own title. Under
     * the shared rule that title went to the right, behind a count that the rule puts first: the row
     * came out as "TOCCA PER MODIFICARE ^ Cosa alleni?", backwards and piled onto the paragraph
     * below it.
     *
     * <p>The two doors at the top of a gym schedule - read a schedule, have Hybrx write it - joined
     * it for the same reason: folded, the title is the only thing that card shows, and at 13px
     * uppercase in the far corner it read as an "expand" hanging off an empty card.
     *
     * <p>Guarded here because the fix is three declarations that look redundant next to the shared
     * rule and read like something to tidy away. They are what keeps these rows the right way
     * round.
     */
    @Test
    @DisplayName("a fold that is a whole card reads as a heading: title first, chevron at the far end")
    void theGoalsFoldIsAHeading() throws IOException {
        String css = read(CSS);

        int rule = css.indexOf(".discipline-card > summary,");
        assertThat(rule).as("the heading-shaped folds have their own rule").isGreaterThan(0);
        String block = css.substring(rule, css.indexOf('}', rule));

        assertThat(block)
                .as("it undoes the shared right alignment, because here the label is the title")
                .contains("justify-content: flex-start")
                .contains("text-align: left");

        // L'ordine e' dichiarato: nel markup la freccia viene per prima, come serve a tutte le
        // altre pieghe, e qui invece va in fondo.
        // La porta era due: .plan-import e .magic-write. La seconda non esiste piu' - nessun
        // elemento la portava - e con lei e' uscita dall'elenco condiviso. Quello che questo
        // controllo dice non cambia: la porta CONDIVIDE la regola del titolo invece di copiarsela.
        assertThat(css.substring(rule, css.indexOf('{', rule)))
                .as("the schedule's door shares the rule rather than copying it")
                .contains(".plan-import > summary");

        assertThat(css).contains(".discipline-card > summary .session-detail-mark,");
        assertThat(css).contains(".discipline-card > summary .card-fold-count {");

        String goals = read(Path.of("src/main/resources/templates/user/goals.html"));
        int mark = goals.indexOf("session-detail-mark");
        assertThat(mark).isGreaterThan(0);
        assertThat(goals.indexOf("card-fold-count"))
                .as("markup order stays [chevron][title][hint]; the CSS is what re-orders it")
                .isGreaterThan(mark);
    }
}
