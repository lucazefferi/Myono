package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Two rules about the last-session card that live in the template and the stylesheet.
 *
 * <p>The first is the order of the four tiles. For a gym session the athlete fixed it: <i>«durata in
 * alto a sinistra, calorie in alto a destra, tonnellaggio in basso a sinistra, qualità in basso a
 * destra»</i> — and in a CSS grid the order on screen <em>is</em> the order in the markup. Nothing
 * else enforces it: moving a tile up while editing something else renders perfectly and silently
 * answers a different question. (That the four are there <em>always</em> is rendered, not read:
 * {@code TheGymCardAlwaysHasFourTilesTest}.)
 *
 * <p>The second is that the fold holding the older sessions has to look like a fold. It was an
 * uppercase line in muted type with no marker, and the athlete read it as a heading — fair, since
 * nothing about it said there was anything behind it.
 */
class LastSessionLayoutTest {

    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/last-session.html");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("the gym tiles are in the athlete's order: duration, calories, tonnage, quality")
    void theGridIsInTheOrderTheAthleteAskedFor() throws IOException {
        String card = read(CARD);
        int gym = card.indexOf("<ul class=\"metric-grid\" th:if=\"${block.isGym()}\">");
        int rest = card.indexOf("<ul class=\"metric-grid\" th:unless=\"${block.isGym()}\">");
        assertThat(gym).as("a grid of its own for a gym session").isPositive();
        assertThat(rest).as("and the old one for everything else").isGreaterThan(gym);
        String gymGrid = card.substring(gym, rest);

        int duration = gymGrid.indexOf("#{lastSession.duration}");
        int calories = gymGrid.indexOf("#{lastSession.calories}");
        int volume = gymGrid.indexOf("#{lastSession.volume}");
        int quality = gymGrid.indexOf("fragments/effectiveness :: tile");
        assertThat(duration).as("top left").isPositive();
        assertThat(duration).isLessThan(calories);
        assertThat(calories).as("then tonnage, bottom left").isLessThan(volume);
        assertThat(volume).as("and the grade, bottom right").isLessThan(quality);
        assertThat(gymGrid)
                .as("the sets and the heart rate have left the gym card: the story and the coaches keep them")
                .doesNotContain("lastSession.sets")
                .doesNotContain("lastSession.hrZone");

        // A run's two figures sit in the first two places and the grade stays last.
        String runGrid = card.substring(rest, card.indexOf("</ul>", rest));
        assertThat(runGrid.indexOf("#{lastSession.distance}"))
                .isLessThan(runGrid.indexOf("#{lastSession.hrZone}"));
        assertThat(runGrid.indexOf("#{lastSession.pace}"))
                .isLessThan(runGrid.indexOf("#{lastSession.hrZone}"));
        assertThat(runGrid.indexOf("#{lastSession.hrZone}"))
                .isLessThan(runGrid.indexOf("fragments/effectiveness :: tile"));
    }

    @Test
    @DisplayName("duration and distance are alternatives, so the grid stays at four tiles")
    void theGridNeverGrowsToFive() throws IOException {
        // showsDuration() is false whenever there is a distance. Asserting the template asks that
        // question rather than printing the duration unconditionally is what keeps a run at four
        // tiles - five would push the grade onto a third row.
        assertThat(read(CARD)).contains("th:if=\"${block.showsDuration()}\"");
    }

    /**
     * One block per workout, drawn from one piece of markup.
     *
     * <p>The card renders the last day's workouts at the top and the previous day's inside the fold,
     * which is two call sites for the same block. They go through a fragment rather than being
     * written out twice: a block carries a delete form, and two copies of a delete form is two forms
     * that will disagree within a month.
     */
    @Test
    @DisplayName("one block per workout, from one definition, drawn in both places")
    void everyWorkoutGetsItsOwnBlock() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("th:fragment=\"sessionBlock\"");
        assertThat(count(card, "last-session :: sessionBlock"))
                .as("the last day at the top, the day before inside the fold")
                .isEqualTo(2);
        assertThat(card)
                .as("a whole day, not one workout of it: a Wednesday of weights and a walk is two")
                .contains("th:each=\"done : ${latest.sessions()}\"")
                .contains("th:each=\"done : ${earlier.sessions()}\"");
        assertThat(card)
                .as("the newest workout of all was half an answer for somebody who lifts and runs")
                .doesNotContain("${lastSessionZone}");
        // The grade travels per block, so two blocks cannot end up showing the same one.
        assertThat(card).contains("rating=${block.rating()}, ratingActivityId=${block.activity().id()}");
    }

    /**
     * The date is printed once per day, not once per workout.
     *
     * <p>The block used to carry "dd/MM HH:mm". With a whole day on the card that is the same date
     * under every workout on it, so the day moved up to the eyebrow and each block keeps its time.
     */
    @Test
    @DisplayName("a block says the time; the day says the date")
    void theDateBelongsToTheDay() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("${when.format(block.activity().startTime(), 'HH:mm')}");
        assertThat(card)
                .as("the eyebrow names the day the blocks under it belong to")
                .contains("${when.formatDate(latest.day(), 'EEEE d MMMM')}")
                .contains("${when.formatDate(earlier.day(), 'EEE d MMM')}");
    }

    /**
     * The newest workout's figures are not behind anything.
     *
     * <p>Reported from a phone showing three sessions, each a heading over a closed fold: the card
     * was a list of headings. What it is named after opens outright; everything else is one tap away
     * behind the count.
     */
    @Test
    @DisplayName("the figures are open wherever the block is drawn")
    void theFiguresAreNeverFolded() throws IOException {
        String card = read(CARD);

        assertThat(card)
                .as("the per-session fold, and the two labels that relabelled it")
                .doesNotContain("class=\"session-detail\"")
                .doesNotContain("session-detail-open")
                .doesNotContain("lastSession.expand");
        assertThat(read(STYLESHEET))
                .as("and its rules, which style nothing once the markup is gone")
                .doesNotContain(".session-detail >")
                .doesNotContain(".session-detail[open]");
    }

    @Test
    @DisplayName("the fold over the older sessions looks like something that opens")
    void theFoldAdvertisesItself() throws IOException {
        String card = read(CARD);
        String css = read(STYLESHEET);

        // A label that counts what it hides cannot be read as a title. It counts the workouts of
        // the day it holds, which is what is behind it.
        assertThat(card).contains("#{lastSession.others(${earlier.count()})}");
        assertThat(card)
                .as("and it is not drawn at all when there is no earlier day")
                .contains("th:if=\"${earlier != null}\"");
        assertThat(card)
                .as("one chevron: the summary draws its own in CSS")
                .doesNotContain("<span class=\"session-detail-mark\" aria-hidden=\"true\"></span>");
        // The chevron every other disclosure here uses, and the accent that means "you can press
        // this" in this interface.
        assertThat(css).contains(".last-session-more > summary::before");
        assertThat(css).contains(".last-session-more[open] > summary::before");
        // Una regola di due selettori soli, non la famiglia delle pieghe dove le due righe stanno
        // insieme con le altre: tolta la modifica delle note (taglio 7, 26/09), nel gruppo sono
        // diventate vicine, e la ricerca per sottostringa le scambiava per la regola che vieta.
        assertThat(css)
                .as("styled in one place: two rules setting the same row is how a control ends up "
                        + "half-restyled")
                .doesNotContainPattern("(?:^|[}/])\\s*\\.last-session-more > summary,\\s*\\.session-bars > summary\\s*\\{");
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

    /**
     * Two workouts in one afternoon are two blocks, and two blocks need a line between them.
     *
     * <p>Reported with a screenshot of the last-session card: the badge column of the second
     * workout — the source pill and "elimina", which sit top right — pressed straight against the
     * figures of the first, with nothing between the two sessions at all. "Sistema la spaziatura,
     * non deve sovrapporsi alla scheda sopra."
     *
     * <p>The separator existed and was written for the wrong half of the card: it applied inside
     * the fold, where the earlier days are, and not to sessions on the newest day, which are
     * siblings drawn one after the other. Somebody who walks in the morning and lifts in the
     * evening is the ordinary case, not the rare one.
     *
     * <p>Measured in the browser before and after, on an athlete with two activities on the same
     * day: nothing between the blocks and the badges flush against the card above, then 18 pixels
     * and a rule, with the badges 35 pixels clear.
     */
    @Test
    @DisplayName("consecutive sessions are separated wherever they are drawn")
    void twoSessionsOnTheSameDayDoNotTouch() throws IOException {
        String css = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);

        assertThat(css)
                .as("the sibling case - two sessions on the newest day - and the first block "
                        + "inside the fold, which is nobody's sibling, share one rule")
                .contains(".last-session-block + .last-session-block,\n"
                        + ".last-session-more .last-session-block {\n"
                        + "  margin-top: 18px;\n"
                        + "  padding-top: 16px;\n"
                        + "  border-top: 1px solid var(--line-soft);\n"
                        + "}");
    }

    /**
     * <b>Il nome della disciplina porta al dettaglio dell'allenamento.</b>
     *
     * <p><i>«Il nome deve essere un link che porta al dettaglio allenamento.»</i> La carta diceva
     * com'è andata e non aveva nessuna porta verso l'allenamento di cui parlava: per aprirlo si
     * passava dallo storico, cioè da una schermata che si apre per cercare, non per continuare
     * quello che si sta già guardando.
     *
     * <p>Dove porta lo decide la carta ({@code LastSessionCard.detailsHref}), come lo storico: la
     * pagina della seduta per la palestra fatta qui, il dettaglio dell'attività per il resto
     * ({@code TheWorkoutSaysWhereItsDetailsAreTest} la rende).
     */
    @Test
    @DisplayName("il nome della disciplina e' un link al dettaglio")
    void theNameOpensTheWorkout() throws IOException {
        String card = read(CARD).replaceAll("(?s)<!--.*?-->", "");

        int titolo = card.indexOf("#{'sport.' + ${#strings.toLowerCase(block.activity().sportType())}}");
        assertThat(titolo).as("il nome della disciplina c'e'").isGreaterThan(0);

        // Il collegamento avvolge PROPRIO quel nome: un <a> altrove nella carta non renderebbe
        // toccabile la parola di cui si sta parlando.
        int apertura = card.lastIndexOf("<a ", titolo);
        assertThat(apertura).as("il nome sta dentro a un collegamento").isGreaterThan(0);
        assertThat(card.substring(apertura, titolo))
                .contains("th:href=\"@{${block.detailsHref()}}\"")
                .as("e dentro alla riga del titolo, non da un'altra parte")
                .doesNotContain("</h3>");

        // E si vede come il titolo che era, non come l'unica parola colorata della pagina: il
        // colore lo prende sotto al dito.
        String css = read(STYLESHEET);
        int regola = css.indexOf("a.session-title-link {");
        assertThat(regola).as("la regola del collegamento c'e'").isGreaterThan(0);
        assertThat(css.substring(regola, css.indexOf('}', regola))).contains("color: inherit");
    }

    /**
     * <b>Le caselle della carta dell'ultima seduta non cambiano da fuori</b> (taglio 5, 26/09). La
     * pagina di un'attività usa le stesse ({@code .metric-grid}, {@code .metric}, {@code .metric-value}:
     * <i>«cliccando "vedi dettagli attività" deve mostrare le stesse informazioni di storico»</i>, e una
     * definizione sola), e il ridisegno di quella pagina è il modo più corto di cambiare la home senza
     * vederlo: una regola nuova su {@code .metric-grid} scritta per l'attività vale anche lì. Quindi le
     * regole che nominano queste classi sono queste e basta; una nuova si aggiunge qui, sapendo che
     * tocca anche la home (critica del server al piano del taglio 5, E10).
     */
    @Test
    @DisplayName("the rules that draw the last-session tiles are these, and nothing else touches them")
    void theSharedTilesAreDrawnInOnePlace() throws IOException {
        String css = read(STYLESHEET).replaceAll("(?s)/\\*.*?\\*/", "");
        java.util.List<String> selectors = new java.util.ArrayList<>();
        java.util.regex.Matcher rule = java.util.regex.Pattern.compile("([^{}]+)\\{[^{}]*\\}").matcher(css);
        while (rule.find()) {
            String selector = rule.group(1).strip().replaceAll("\\s+", " ");
            if (SHARED_TILES.matcher(selector).find()) {
                selectors.add(selector.startsWith(".gauge-score") ? "(la regola delle cifre tabulari)"
                        : selector.startsWith(".microlbl") ? "(la regola delle etichette)" : selector);
            }
        }
        assertThat(selectors).containsExactlyInAnyOrder(
                "(la regola delle cifre tabulari)",
                "(la regola delle etichette)",
                ".metric-grid",
                ".metric",
                ":root[data-theme=\"light\"] .metric",
                ".metric-label",
                ".metric-value",
                ".metric-value.metric-missing",
                ".metric-grid .metric-label, .tile .tile-label",
                ".metric-label > .ico, .tile-label > .ico");
    }

    /**
     * Le classi delle caselle condivise, <b>etichetta compresa</b>: la prima stesura vedeva
     * {@code .metric} con un confine dopo, e {@code .metric-label} - l'etichetta delle stesse caselle -
     * passava, perché dopo {@code .metric} viene un trattino (verifica delle prove, V18: una regola
     * nuova sulle etichette cambiava la home dalla pagina dell'attività, e restava verde).
     */
    private static final java.util.regex.Pattern SHARED_TILES =
            java.util.regex.Pattern.compile("\\.(metric-grid|metric|metric-value|metric-label)(?![-\\w])");

    /** La guardia prova il suo pattern: ogni grafia che promette di vedere, e quelle che lascia passare. */
    @Test
    @DisplayName("la guardia delle caselle vede ogni classe delle caselle, e non le altre")
    void theGuardSeesEverySpelling() {
        for (String seen : new String[] {".metric-grid", ".card .metric", ".metric-value.metric-missing",
                ".card .metric-label", ".metric-label > .ico", "div.metric", ".metric:hover"}) {
            assertThat(SHARED_TILES.matcher(seen).find()).as(seen).isTrue();
        }
        for (String passes : new String[] {".metrics", ".metric-labels", ".body-metric", ".metric_x",
                ".tile-label"}) {
            assertThat(SHARED_TILES.matcher(passes).find()).as(passes).isFalse();
        }
    }
}
