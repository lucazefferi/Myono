package app.myono.view;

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
        int quality = gymGrid.indexOf("last-session :: fourthTile");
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
                .isLessThan(runGrid.indexOf("last-session :: fourthTile"));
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
     * <p>The last day's workouts are big blocks; since 13/12 the previous day's are small cards (`miniBlock`), each drawn
     * from one fragment.
     */
    @Test
    @DisplayName("one block per workout of the last day, one small card per workout of the day before")
    void everyWorkoutGetsItsOwnBlock() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("th:fragment=\"sessionBlock\"").contains("th:fragment=\"miniBlock\"");
        assertThat(count(card, "last-session :: sessionBlock")).as("the last day only").isEqualTo(1);
        assertThat(count(card, "last-session :: miniBlock")).as("the day before only").isEqualTo(1);
        assertThat(card)
                .as("a whole day, not one workout of it: a Wednesday of weights and a walk is two")
                .contains("th:each=\"done : ${latest.sessions()}\"")
                .contains("th:each=\"done : ${earlier.sessions()}\"");
        assertThat(card)
                .as("the newest workout of all was half an answer for somebody who lifts and runs")
                .doesNotContain("${lastSessionZone}");
        // The grade travels per block, so two blocks cannot end up showing the same one; and only the newest has the button.
        assertThat(card).contains("th:with=\"rating=${block.rating()}\"")
                .contains("assessHere=${doneAt.first}");
    }

    /**
     * Each workout's row says its day and its time (11/12, Luca: «Togli la scritta ultimo allenamento, giorno, già la data ce
     * l'ha sulla scheda dell'ultimo allenamento»). Until then the day was an eyebrow over the card, «Ultima sessione · giovedì
     * 10 dicembre». Since 13/12 the day is «Oggi», «Ieri» or the date (`dayWord`), then the source, then the time, on one line
     * (Luca: «data orario e fonte» su una riga); the head of the day before names its day in full.
     */
    @Test
    @DisplayName("a row says its day, its source and its time; no eyebrow over the card")
    void theRowSaysTheDay() throws IOException {
        String card = read(CARD).replaceAll("(?s)<!--.*?-->", "");

        assertThat(card).contains("th:fragment=\"dayWord(moment)\"")
                .contains("#{lastSession.today}").contains("#{lastSession.yesterday}")
                .contains("dayWord(${block.activity().startTime()})")
                .containsPattern("class=\"last-session-time\"\\s+th:text=\"\\$\\{when.format\\(block.activity\\(\\).startTime\\(\\), 'HH:mm'\\)\\}\"")
                .contains("block=${done}, assessHere=${doneAt.first}")
                .doesNotContain("lastSession.heading")
                .doesNotContain("${when.formatDate(latest.day(), 'EEEE d MMMM')}")
                .contains("when.formatDate(earlier.day(), 'EEEE d MMMM')");
        String sub = card.substring(card.indexOf("<span class=\"record-sub last-session-sub\">"));
        sub = sub.substring(0, sub.indexOf("</span>\n", sub.indexOf("last-session-time")));
        assertThat(sub.indexOf("dayWord")).as("the day first").isLessThan(sub.indexOf("last-session-source"));
        assertThat(sub.indexOf("last-session-source")).as("then the source, then the time")
                .isLessThan(sub.indexOf("last-session-time"));
    }

    /**
     * One workout is one card: a face, the edge and the shadow of a card round its row, its four tiles and its upload, 16 from
     * the section's edge as the tiles are 16 from the frame (11/12, Luca: «rendi un po' più evidente che è una scheda unica»,
     * «Bordo esterno uguale a quello interno», «non è abbastanza evidente»).
     */
    @Test
    @DisplayName("one workout is one card, its frame as far from the edge as the tiles from the frame")
    void theWorkoutIsOneCard() throws Exception {
        Cascade css = Cascade.app();
        java.util.List<Cascade.El> block = Cascade.chain("html", "body", "main.app-shell",
                "section#sezione-allenamenti.card.home-section", "section#last-session.card.last-session", "div.last-session-block");
        Cascade.Context phone = Cascade.Context.PHONE;
        assertThat(css.winner(block, "border", phone).value()).isEqualTo("1px solid var(--line)");
        assertThat(css.winner(block, "box-shadow", phone).value()).contains("var(--shadow-card)");
        assertThat(css.winner(block, "padding", phone).value()).isEqualTo("0 16px 16px");
        assertThat(css.winner(block, "margin-inline", phone).value())
                .as("the section and the card around the block leave 20: the frame takes back 4").isEqualTo("-4px");
        java.util.List<Cascade.El> row = new java.util.ArrayList<>(block);
        row.addAll(Cascade.chain("div.record-tile.last-session-row"));
        assertThat(css.winner(row, "border-bottom", phone).value()).isEqualTo("1px solid var(--line-soft)");
        assertThat(css.winner(row, "box-shadow", phone).value()).isEqualTo("none");
    }

    /** The stars of «Valuta questo allenamento» twinkle like the magic (11/12, Luca: «le stelline del valuta devono essere animate»). */
    @Test
    @DisplayName("the stars of the assess tile twinkle, and stop with reduced motion")
    void theAssessStarsTwinkle() throws IOException {
        String css = read(Path.of("src/main/resources/static/css/app.css"));
        // Since 12/12 the icon itself twinkles, everywhere it is drawn (Luca: «Stelline animate ovunque come in home»).
        assertThat(read(Path.of("src/main/resources/templates/fragments/box-comment.html"))).contains("box-ask-icon")
                .contains("icon('ai')");
        // Since 15/12 each star is a drawing of its own, and the drawing twinkles (NoDrawingAnimatesInsideTest).
        assertThat(css).contains(".ico-ai > svg, .ico-magic > svg {").contains("animation: magic-twinkle 2.4s ease-in-out infinite;")
                .containsPattern("prefers-reduced-motion: reduce\\) \\{\\s*\\.ico-magic > svg,\\s*\\.ico-ai > svg \\{ animation: none; \\}");
        assertThat(read(Path.of("src/main/resources/templates/fragments/icons.html")))
                .as("always three stars (12/12)").containsPattern("th:case=\"'ai'\" class=\"ico ico-ai\"[\\s\\S]*?(<svg[^>]*><path[^>]*>[\\s\\S]*?){3}</span>");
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

    /**
     * The day before is small cards under its own head, and nothing folds (13/12, Luca: «L'allenamento precedente così fa
     * schifo, sistema con icona, disciplina, data e anteprima palestra o corsa»). Until then it was a fold, «Il giorno prima ·
     * giovedì 24 settembre · 1 allenamento», that opened the same big blocks as the day on top.
     */
    @Test
    @DisplayName("the day before is small cards under a head with its day, and a way to the whole history")
    void theDayBeforeIsSmallCards() throws IOException {
        String card = read(CARD).replaceAll("(?s)<!--.*?-->", "");

        assertThat(card)
                .contains("class=\"last-session-before\" th:if=\"${earlier != null}\"")
                .contains("#{lastSession.before}")
                .contains("#{lastSession.allHistory}")
                .doesNotContain("lastSession.before.count")
                .doesNotContain("last-session-more")
                .doesNotContain("<details");
        String mini = card.substring(card.indexOf("th:fragment=\"miniBlock\""), card.indexOf("th:fragment=\"miniRace\""));
        assertThat(mini)
                .as("the whole card opens the workout").contains("th:href=\"@{${block.detailsHref()}}\"")
                .as("the sport's icon, the name, day and time and the source").contains("last-session-ico")
                .contains("last-session-mini-name").contains("dayWord(").contains("last-session-mini-src")
                .as("the silhouettes of a gym workout, the heart line of the others")
                .contains("is-muscles").contains("is-heart")
                .as("no share and no X: they are on the workout's page").doesNotContain("orb-x");

        String css = read(STYLESHEET).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).as("the fold's rules went with it")
                .doesNotContain("last-session-more").doesNotContain("last-session-fold");
    }

    /**
     * <b>No rule for a class nobody draws.</b> The 27/09 row replaced the title, the badge, «Vedi dettagli
     * attività», «Elimina» and the line of the date; their rules go with them, and so do the two chevrons
     * of the old fold. A rule left behind styles nothing today and restyles the next element that happens
     * to take the name.
     */
    @Test
    @DisplayName("the classes the old card head used are gone from the templates and from the stylesheet")
    void noRuleForTheOldHead() throws IOException {
        String css = read(STYLESHEET).replaceAll("(?s)/\\*.*?\\*/", "");
        StringBuilder templates = new StringBuilder();
        try (java.util.stream.Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                templates.append(read(file).replaceAll("(?s)<!--.*?-->", ""));
            }
        }
        for (String dead : java.util.List.of("last-session-open", "last-session-actions", "last-session-when",
                "session-title-link")) {
            java.util.regex.Pattern word = java.util.regex.Pattern.compile("(?<![\\w-])" + dead + "(?![\\w-])");
            assertThat(word.matcher(templates).find()).as("%s in a template", dead).isFalse();
            assertThat(word.matcher(css).find()).as("a rule for %s, which nothing draws", dead).isFalse();
        }
        assertThat(css)
                .as("the 34-point share of the old title row")
                .doesNotContainPattern("button\\.session-share\\s*\\{");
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
     *
     * <p>Dal 27/09 ogni blocco comincia con la sua riga incorniciata, che dice da se' dove comincia: il
     * filo sopra a una cornice erano due righe, e sotto alla riga-piega un filo, trentatre punti vuoti e
     * la riga. Resta lo stacco fra due blocchi, e la riga ha il suo margine sopra - anche la prima dentro
     * alla piega, che fratello di un blocco non e'.
     *
     * <p>Dal 13/10 lo stacco era di quaranta, anche sopra al primo blocco nella piega: la X di un allenamento stava sopra
     * alla sua riga, in quello spazio. Dal 24/10 la X e' nella riga e il blocco finisce con «Carica foto o file .FIT»:
     * ventotto. Dal 11/12 ogni allenamento e' una tessera con la sua cornice, e sedici bastano.
     */
    @Test
    @DisplayName("consecutive sessions are separated wherever they are drawn")
    void twoSessionsOnTheSameDayDoNotTouch() throws IOException {
        String css = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(css)
                .as("two sessions on the newest day are kept apart")
                .contains(".last-session-block + .last-session-block { margin-top: 16px; }");
        java.util.List<Cascade.El> row = Cascade.chain("html", "body", "main.app-shell",
                "section#last-session.card.last-session",
                "div.last-session-block", "div.record-tile.last-session-row");
        row.set(row.size() - 1, row.get(row.size() - 1).at(true, false));
        assertThat(Cascade.px(Cascade.app().winner(row, "margin-top", Cascade.Context.PHONE)))
                .as("the row is the head of its card, flush with the frame, first child or not").isEqualTo(0);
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
     * ({@code TheWorkoutSaysWhereItsDetailsAreTest} la rende). Dal 27/09 il nome sta nel collegamento
     * della riga, come nello storico: la sagoma, il nome e la riga piccola sono un bersaglio solo.
     */
    @Test
    @DisplayName("il nome della disciplina e' un link al dettaglio")
    void theNameOpensTheWorkout() throws IOException {
        String card = read(CARD).replaceAll("(?s)<!--.*?-->", "");

        int titolo = card.indexOf("#{'sport.' + ${#strings.toLowerCase(block.activity().sportType())}}",
                card.indexOf("th:fragment=\"sessionBlock\""));
        assertThat(titolo).as("il nome della disciplina c'e'").isGreaterThan(0);

        // Il collegamento avvolge PROPRIO quel nome: un <a> altrove nella carta non renderebbe
        // toccabile la parola di cui si sta parlando.
        int apertura = card.lastIndexOf("<a ", titolo);
        assertThat(apertura).as("il nome sta dentro a un collegamento").isGreaterThan(0);
        assertThat(card.substring(apertura, titolo))
                .contains("class=\"record-open\"")
                .contains("th:href=\"@{${block.detailsHref()}}\"")
                .as("e il collegamento non si chiude prima del nome")
                .doesNotContain("</a>");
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
                // 13/10: la quinta casella di una corsa con il battito (la qualita') prende tutta la riga, solo sulla home.
                ".last-session-block > .metric-grid > .metric:last-child:nth-child(odd)",
                // 02/12: «Valuta questo allenamento» è la quarta casella dell'allenamento in cima, un bottone nella griglia.
                ".metric-grid > .metric-ask-slot",
                // 13/12: in «Attività recenti» le etichette non vanno a capo e la cifra è un po' più piccola, perché a 360
                // «CALORIE TOTALI» stia nella casella - solo nei blocchi della home.
                ".last-session-block .metric",
                ".last-session-block .metric-label",
                ".last-session-block .metric-value",
                ".metric",
                ".metric-label",
                ".metric-value",
                ".metric-value.metric-missing",
                ".metric-grid .metric-label, .tile .tile-label",
                ".metric-label > .ico, .tile-label > .ico",
                // La carta della corsa dal vivo nella pagina della seduta (10/10): caselle strette a 360, e solo dentro
                // .live-recap-figures - la home non le vede.
                ".live-recap-figures .metric",
                // 16/11: due per due, e con una casella in meno l'ultima prende la riga intera - solo nella carta dal vivo.
                ".live-recap-figures > .metric:last-child:nth-child(odd)",
                ".live-recap-figures .metric-label",
                ".live-recap-figures .metric-value",
                ".live-recap-figures .metric-value small",
                // Le tre medie della pagina dell'andamento di calorie, passi e sonno (23/10): tre caselle su una riga a
                // 360, solo dentro .phone-averages-grid - la home non le vede.
                ".phone-averages-grid .metric",
                ".phone-averages-grid .metric-label",
                ".phone-averages-grid .metric-value",
                // E quella del grafico che si vede, accesa nel colore della linea (23/10).
                ".phone-averages-grid .metric.is-current");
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
