package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
    private static final Path LAST_SESSION =
            Path.of("src/main/resources/templates/fragments/last-session.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");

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
     * con il check-up sotto la parola dello stato e l'allenamento in corso dentro alla sua carta
     * (vedi {@link #theRunningWorkoutIsRightUnderTheRing}), i numeri subito dopo perche' dall'anello
     * non si staccano (Luca: <i>«questa settimana e bruciate in allenamento rimettila sotto la
     * hero»</i>), poi «Oggi» e la settimana. Da li' in giu' l'ordine di prima.
     *
     * <p><b>Dal 30/09 l'ordine e' «stato attuale, azione di oggi, nutrizione, pianificazione, statistiche passate»</b>
     * (Luca): sotto «Oggi» le carte delle sedute di oggi, poi l'alimentazione - <i>«l'inserimento dei pasti e' l'azione che
     * l'utente ripete piu' spesso durante la giornata»</i> - poi la settimana, e in fondo l'ultima seduta e i sette giorni.
     * Quello che si diceva qui sopra sul posto del cibo, sotto l'ultima seduta, non vale piu'.
     */
    @Test
    @DisplayName("testata, «Oggi», le sedute di oggi, la settimana, il cibo, poi la cronologia")
    void theCardsAreInDecisionOrder() throws IOException {
        String page = read(DASHBOARD).replaceAll("(?s)<!--.*?-->", "");

        List<String> expected = List.of(
                "class=\"page-top page-top-hero\"",           // what day is it, and hello
                "id=\"sezione-oggi\"",         // le carte-sezione (29/09): una carta per argomento
                "readiness-hero :: hero",       // can I train today, how do I feel, what am I doing,
                                                // and beside the ring what it is made of (28/09)
                "week-strip :: today",          // cosa devo fare ora: la prossima seduta, prima del risultato e della gara
                                                // (Luca, 02/11 sera: check-up, seduta, risultato, gara)
                "week-strip :: resultCards",    // com'e' andata la gara: una carta in «In programma» dal 01/11
                "id=\"sezione-programma\"",    // dal 05/10 sopra al cibo: «sposta intero box piano di allenamento sopra a nutrizione»
                "next-workout :: nextWorkout",  // cosa tiene la settimana
                "nutrition-card :: nutritionCard", // cosa ho mangiato: l'azione ripetuta piu' spesso (30/09)
                "id=\"sezione-allenamenti\"",
                "last-session :: lastSession",  // what did I just do (i sette giorni hanno una pagina loro dal 02/11)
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
     * <b>L'allenamento in corso subito sotto l'anello</b>, e non sotto la carta intera dell'anello.
     *
     * <p>Davide: <i>«appena io clicco esegui scheda, in home page subito sotto l'anello deve apparire
     * un reminder»</i>. Nel primo taglio stava dopo la carta dell'anello, che porta anche la lettura
     * del coach, «Riprova» e la riga per chiedere: con i tre avvisi in cima il promemoria finiva a
     * 1007 punti, fuori dal primo schermo (verifiche del 26/09). Adesso sta dentro alla carta, fra
     * l'anello con le sue parole e il coach.
     */
    @Test
    @DisplayName("l'allenamento in corso sta dentro la carta dell'anello, fra l'anello e il coach")
    void theRunningWorkoutIsRightUnderTheRing() throws IOException {
        String dashboard = read(DASHBOARD).replaceAll("(?s)<!--.*?-->", "");
        assertThat(dashboard)
                .as("non piu' una carta della home dopo l'anello")
                .doesNotContain("running-workout :: runningWorkout");

        String hero = read(HERO).replaceAll("(?s)<!--.*?-->", "");
        hero = hero.substring(hero.indexOf("th:fragment=\"hero\""), hero.indexOf("th:fragment=\"numbers\""));
        int ring = hero.indexOf("class=\"readiness-text\"");
        int numbers = hero.indexOf("readiness-hero :: numbers");
        int running = hero.indexOf("running-workout :: runningWorkout");
        // Dal 28/09 i numeri stanno accanto all'anello, nella stessa carta (mock in
        // docs/lavoro/mock-mobile/condizione/): dopo le sue parole, prima dell'allenamento in corso.
        assertThat(numbers).as("i numeri accanto all'anello").isGreaterThan(ring);
        assertThat(running).as("e l'allenamento in corso sotto").isGreaterThan(numbers);
        int coach = hero.indexOf("box-comment :: forBox('LOAD')");
        assertThat(ring).isGreaterThan(-1);
        assertThat(running).as("dentro la carta dell'anello").isGreaterThan(ring);
        assertThat(coach).as("e il coach sotto di lui").isGreaterThan(running);
    }

    /**
     * <b>I sette giorni restano aperti e non si piegano</b>: <i>Davide asked for this one back open
     * and not collapsible at all</i>. Una decisione senza guardia si disfa in silenzio: una piega
     * aggiunta si rende, funziona, e nessuno se ne accorge finché Davide non lo rivede.
     */
    @Test
    @DisplayName("i sette giorni non stanno dentro una piega")
    void theSevenDaysAreNotFolded() throws IOException {
        // Dal 02/11 il grafico sta nella sua pagina (Luca: «toglilo dalla home e metti solo una voce in storico allenamento»).
        assertThat(read(DASHBOARD).replaceAll("(?s)<!--.*?-->", "")).doesNotContain("id=\"days\"");
        String page = read(Path.of("src/main/resources/templates/fragments/seven-days.html")).replaceAll("(?s)<!--.*?-->", "");
        int days = page.indexOf("id=\"days\"");
        assertThat(days).isGreaterThan(-1);
        String card = page.substring(days, page.indexOf("</section>", days));
        assertThat(card.indexOf("class=\"day-bars\"")).isGreaterThan(-1);
        assertThat(card.substring(0, card.indexOf("class=\"day-bars\"")))
                .as("nessuna piega intorno alle colonne (il «?» del titolo e' una spiegazione, non una piega)")
                .doesNotContain("card-fold")
                .doesNotContainPattern("<details(?![^>]*class=\"explain\")");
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
                .contains("#{lastSession.before.count(${earlier.count()})}")
                .contains("th:each=\"done : ${earlier.sessions()}\"");
        assertThat(fragment)
                .as("the second list of recent workouts went with the old shape")
                .doesNotContain("recentActivities")
                .contains("@{/sessions}");
    }

    private static int count(String haystack, String needle) {
        int found = 0;
        for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + 1)) {
            found++;
        }
        return found;
    }
}
