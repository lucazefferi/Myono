package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The shape of the home: what order the cards are in, and what is open when it loads.
 *
 * <p>Both come from Davide's audit of the dashboard, and both are the kind of rule that decays
 * silently. A card added in the wrong place still renders. A {@code <details>} left open still
 * works. Nothing fails, the page just grows back — which is how it reached five screens the first
 * time.
 */
class DashboardShapeTest {

    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path NUTRITION =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    private static final Path LAST_SESSION =
            Path.of("src/main/resources/templates/fragments/last-session.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Decisions first, then the record.
     *
     * <p>Eating moved because of how often it is asked about, not because it matters more than a
     * chart: several times a day against once a week. It was seventh, under two histories. The gym
     * schedule follows the plan it belongs to rather than sitting between them.
     *
     * <p>Poi e' sceso di un posto ancora, sotto l'ultima seduta: <i>"box nutrizione spostalo sotto
     * box ultima sessione"</i>. La home si legge dall'alto e le carte di sopra rispondono tutte alla
     * stessa domanda — cosa sto facendo con l'allenamento — mentre questa ne apre un'altra. In mezzo
     * spezzava il filo e rimandava piu' in basso proprio la carta che chiude il discorso di sopra.
     * Resta sopra le due cronologie, che e' il punto per cui era salita.
     *
     * <p><b>Dal 26/09 la testa e' quella del mock 01</b>: la data e il saluto come testata, l'anello
     * con il check-up sotto la parola dello stato, l'allenamento in corso subito sotto l'anello (Davide:
     * <i>«in home page subito sotto l'anello deve apparire un reminder»</i>), i numeri subito dopo
     * perche' dall'anello non si staccano (Luca: <i>«questa settimana e bruciate in allenamento
     * rimettila sotto la hero»</i>), poi «Oggi» e la settimana. Da li' in giu' l'ordine di prima.
     */
    @Test
    @DisplayName("the cards run heading, readiness, today, the week, then the record newest-first")
    void theCardsAreInDecisionOrder() throws IOException {
        String page = read(DASHBOARD).replaceAll("(?s)<!--.*?-->", "");

        List<String> expected = List.of(
                "class=\"page-top\"",           // what day is it, and hello
                "readiness-hero :: hero",       // can I train today, and how do I feel
                "running-workout :: runningWorkout", // what am I doing right now
                "readiness-hero :: numbers",    // what the ring is made of
                "home-today :: today",          // what is there to do today
                "next-workout :: nextWorkout",  // what does the week look like
                "plan-card :: planCard",        // what am I meant to do
                "last-session :: lastSession",  // what did I just do
                "nutrition-card :: nutritionCard", // what have I eaten
                "id=\"days\"",                  // what has this week been
                "id=\"volume\"",                // how has the month gone
                "memory-card",                  // what has it noticed
                "class=\"sync-line\"");         // set up once

        int previous = -1;
        for (String marker : expected) {
            int at = page.indexOf(marker);
            assertThat(at).as("%s is on the page", marker).isGreaterThan(-1);
            assertThat(at).as("%s comes after everything above it", marker).isGreaterThan(previous);
            previous = at;
        }
    }

    /**
     * One day is on the card, the day before it is behind one control.
     *
     * <p>Reported twice from a phone. First the card drew a block per discipline, each one a heading
     * over a closed fold, so what an athlete met was a list of headings with no figures on it — and
     * beneath them a second fold held a list of the same workouts again. Then, with that fixed, the
     * grouping itself was wrong: <i>"deve mostrare solo l'ultima giornata di allenamento e ad
     * espansione la penultima"</i>.
     *
     * <p>So the unit is a day. The last one open with everything on it, the one before it behind a
     * control that counts, and the history page linked at the foot of that.
     */
    @Test
    @DisplayName("the last day is open and the day before it is behind a single counted fold")
    void oneDayIsOpenAndTheDayBeforeIsBehindOneFold() throws IOException {
        String fragment = read(LAST_SESSION);

        assertThat(fragment)
                .as("two days, and the first drawn outside any disclosure")
                .contains("latest=${trainingDays[0]}")
                .contains("th:each=\"done : ${latest.sessions()}\"");
        // Counted on the opening tag with its class, not on the word: the comments explain why the
        // per-session folds went, and naming them there must not fail this.
        assertThat(count(fragment, "<details class="))
                .as("exactly one disclosure on the card")
                .isEqualTo(1);
        assertThat(fragment)
                .as("and it counts the workouts of the day it holds")
                .contains("#{lastSession.others(${earlier.count()})}")
                .contains("th:each=\"done : ${earlier.sessions()}\"");
        assertThat(fragment)
                .as("the second list of recent workouts went with the old shape")
                .doesNotContain("recentActivities")
                .contains("@{/sessions}");
    }

    /**
     * Logging a meal is behind a "+", and comes back open when there is something to read.
     *
     * <p>The audit's item for this card is four bars and a "+". The auto-open is not decoration: the
     * coach's sentence about the plate just logged, and any failure to read it, both arrive on the
     * swap that logged the meal — inside this fold. A reply that lands inside something the athlete
     * has to reopen is a reply nobody sees.
     */
    @Test
    @DisplayName("the meal form is folded, and unfolds when it has an answer in it")
    void theMealFormIsFoldedUntilItIsWanted() throws IOException {
        String fragment = read(NUTRITION);

        assertThat(fragment).contains("<details class=\"meal-log\"");
        assertThat(fragment).contains(
                "th:attr=\"open=${nutritionAdvice != null or nutritionError != null} ? 'open' : null\"");
        assertThat(fragment)
                .as("the four bars stay open: they are what the card is for")
                .contains("<ul class=\"macro-list\" data-when-seen>");
    }

    /**
     * The glow marks the one button that starts something.
     *
     * <p>It used to be on every button, on the reasoning that an outlined button should read as lit.
     * On a real dashboard that is eight or nine haloes down the page, and the control that begins a
     * workout looks exactly like the control that expands a fold.
     */
    /**
     * <p><b>La proprieta' e non il conteggio.</b> Era {@code isEqualTo(1)}, ed e' fallito su due
     * controlli nuovi che il bagliore ce l'hanno per la stessa ragione del bottone pieno: sono
     * riempiti nel colore dell'accento. Un uguale qui e' un numero che sale a ogni comando nuovo, e
     * il modo piu' rapido di rifarlo verde e' alzarlo senza guardare - cioe' esattamente il gesto
     * che lascerebbe passare il ritorno degli otto aloni.
     *
     * <p>La regola vera non e' "uno solo": e' che <b>l'alone appartiene al pieno</b>. Un bottone
     * contornato che si accende e' il difetto da cui questa regola e' nata, e si riconosce da solo -
     * ha il bagliore e non ha il fondo dell'accento.
     */
    @Test
    @DisplayName("only an accent-filled control glows")
    void theGlowBelongsToThePrimaryButton() throws IOException {
        String css = read(CSS);

        List<String> lit = blocksDeclaring(css, "box-shadow: var(--glow-accent-strong);");
        assertThat(lit).as("il bottone pieno, almeno").isNotEmpty();
        for (String block : lit) {
            assertThat(block)
                    .as("l'alone largo va su cio' che e' riempito nel colore dell'accento,"
                            + " non su un contorno che si accende")
                    .contains("background: var(--accent)");
        }
        assertThat(count(css, "box-shadow: var(--glow-accent-soft);"))
                .as("the quiet glow is down to the chat's floating jump button")
                .isEqualTo(1);
    }

    /** I corpi delle regole che dichiarano una cosa, uno per occorrenza. */
    private static List<String> blocksDeclaring(String css, String declaration) {
        List<String> blocks = new ArrayList<>();
        for (int at = css.indexOf(declaration); at >= 0; at = css.indexOf(declaration, at + 1)) {
            int open = css.lastIndexOf('{', at);
            int close = css.indexOf('}', at);
            if (open >= 0 && close > open) {
                blocks.add(css.substring(open, close));
            }
        }
        return blocks;
    }

    /**
     * Le icone delle discipline cadono sotto le loro colonne.
     *
     * <p>Sono due file separate — le barre e, sotto, le icone — allineate solo dal fatto che hanno lo
     * stesso passo e lo stesso ordine. Cambiare il gap di una delle due le fa divergere, e il difetto
     * non si vede leggendo il foglio: si vede a schermo, su una settimana con tre discipline, come
     * un'icona che sta fra due barre invece che sotto una.
     *
     * <p>La percentuale non c'è più: <i>"togli le percentuali, abbiamo già la linea che indica il
     * 100%"</i>. Una riga tratteggiata che attraversa ogni settimana dice la stessa cosa guardando,
     * mentre tre percentuali per settimana per cinque settimane sono quindici numeri da leggere per
     * sapere una cosa che il disegno dice da solo.
     */
    @Test
    @DisplayName("le icone delle discipline hanno il passo delle barre, e le percentuali sono sparite")
    void theDisciplineIconsLineUpWithTheirBars() throws IOException {
        String css = read(CSS);

        assertThat(gapOf(css, ".volume-icons {"))
                .as("stesso passo della fila delle barre, o le due file divergono")
                .isEqualTo(gapOf(css, ".volume-bar-split {"));

        String dashboard = Files.readString(
                Path.of("src/main/resources/templates/dashboard/index.html"), StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");
        int split = dashboard.indexOf("volume-split-figures");
        assertThat(split).as("il blocco delle cifre di una settimana divisa").isGreaterThan(0);
        assertThat(dashboard.substring(split, dashboard.indexOf("</span>", split)))
                .as("resta la quantita' assoluta, che la linea del 100% non dice")
                .doesNotContain("percentOfTarget");
    }

    /** Il gap dichiarato in un blocco, in pixel. */
    private static int gapOf(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("%s is declared", selector).isGreaterThan(0);
        String block = css.substring(at, css.indexOf('}', at));
        int gap = block.indexOf("gap:");
        assertThat(gap).as("%s sets a gap", selector).isGreaterThan(0);
        return Integer.parseInt(
                block.substring(gap + 4, block.indexOf("px", gap)).strip());
    }

    private static int count(String haystack, String needle) {
        int found = 0;
        for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + 1)) {
            found++;
        }
        return found;
    }
}
