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
    @DisplayName("testata, «Oggi», gli allenamenti, la settimana, poi il cibo")
    void theCardsAreInDecisionOrder() throws IOException {
        String page = read(DASHBOARD).replaceAll("(?s)<!--.*?-->", "");

        List<String> expected = List.of(
                "class=\"page-top home-date\"",           // what day is it, and hello
                "id=\"sezione-oggi\"",         // le carte-sezione (29/09): una carta per argomento
                "readiness-hero :: hero",       // can I train today, how do I feel, what am I doing,
                                                // and beside the ring what it is made of (28/09)
                "memory-card",                  // what has it noticed: in «Oggi» since 14/12, under its content
                "class=\"sync-line\"",          // set up once: in «Oggi» too, or it sat under every tab
                // Since 18/12 the workouts before the plan (Luca: «Inverti queste due sezioni»).
                "id=\"sezione-allenamenti\"",
                "last-session :: lastSession", // what did I just do (i sette giorni hanno una pagina loro dal 02/11)
                "id=\"sezione-programma\"",    // dal 05/10 sopra al cibo: «sposta intero box piano di allenamento sopra a nutrizione»
                "next-workout :: nextWorkout",  // cosa tiene la settimana, e dal 06/12 sotto di lei le carte di «In programma»:
                                                // il check-up, la prossima seduta, il risultato, la gara (week-strip :: upNext)
                // Since 14/12 night the parts are the slides of the carousel, in the order of the tabs: the food is last.
                "nutrition-card :: nutritionCard");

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
     * The last fifteen activities, five to a page, each one a fold (16/12, Luca: «attività recenti mostra elenco delle ultime 5
     * attività come in primo screen (compresso), paginato a 5 [...] Ogni attività compressa deve avere comando per espanderla»).
     *
     * <p>Reported twice from a phone before that. First the card drew a block per discipline, each one a heading over a closed
     * fold; then the last day was open and the day before behind a fold, then (13/12) small cards. A day still groups the rows,
     * so a Wednesday of weights and a walk is two rows of one day.
     */
    @Test
    @DisplayName("fifteen activities in pages of five, each a fold, with the history and the records under them")
    void fifteenActivitiesInPagesOfFive() throws IOException {
        String fragment = read(LAST_SESSION);

        assertThat(fragment)
                .contains("RecentActivity).pagesOf(trainingDays, T(app.myono.service.LastSessionsService).A_PAGE)")
                .contains("th:each=\"page, pageAt : ${pages}\"")
                .contains("th:each=\"row : ${page}\"");
        // Counted on the opening tag with its class, not on the word: the comments explain why the folds went and came back.
        assertThat(count(fragment, "<details class=\"recent-fold\""))
                .as("a race and a workout, each a fold").isEqualTo(2);
        assertThat(fragment)
                .as("the second list of recent workouts went with the old shape")
                .doesNotContain("recentActivities")
                .contains("@{/sessions}").contains("@{/storico/record}");
    }

    /** Luca, 23/12, with the box circled under a closed row: «Deve apparire solo quando aperto la scheda non fisso». */
    @Test
    @DisplayName("the coach on the newest workout shows with its row open, and not under a closed one")
    void theCoachOnTheNewestWorkoutShowsWithItsRowOpen() throws IOException {
        String fragment = read(LAST_SESSION);
        int fold = fragment.indexOf("<details class=\"recent-fold\"\n");
        int box = fragment.indexOf("box-comment :: forBox('LAST_SESSION')", fold);
        assertThat(fold).isPositive();
        assertThat(fragment.substring(fold, box)).as("the box follows its fold, in the same row")
                .contains("</details>").doesNotContain("</li>");

        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8))
                .contains("\n.recent-fold:not([open]) ~ .box-comment { display: none; }");
    }

    private static int count(String haystack, String needle) {
        int found = 0;
        for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + 1)) {
            found++;
        }
        return found;
    }
}
