package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.service.HistoryAndRecordsService;

/**
 * I quattro elenchi si sfogliano, dieci per volta — e il coach non se ne accorge.
 *
 * <p>Chiesto così: <i>«metti la paginazione a tutti e tre, 10 elementi per pagina; ovviamente il
 * modello deve poter vedere tutto o decidere che lasso di tempo vedere o prelevare»</i>. Lo storico
 * allenamenti era già paginato (trenta per pagina); gli altri tre no, e due di loro avevano un
 * <b>tetto senza pager</b> — cinquanta infortuni, e il cinquantunesimo non esisteva per nessuno.
 *
 * <p><b>La seconda metà è la più importante</b>, ed è quella che questa prova sorveglia meglio: il
 * numero di pagina è una cosa dello schermo. Quello che finisce nel prompt del coach non passa dai
 * metodi paginati — gli infortuni aperti si leggono tutti, le date segnate hanno la loro finestra —
 * perché un coach che ignora il decimo infortunio «perché è sulla seconda pagina» è un coach che
 * sbaglia per una ragione che non esiste nel suo mondo.
 */
class TheHistoriesArePagedTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/HistoryAndRecordsService.java");
    private static final Path EVENTS =
            Path.of("src/main/java/app/hybrx/service/AthleteEventService.java");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/HistoryController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Senza commenti: spiegano perché una cosa non c'è, e un doesNotContain li trova. */
    private static String source(Path path) throws IOException {
        return read(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
    }

    @Test
    @DisplayName("una pagina e' dieci righe, e sono le stesse dieci su tutti e tre gli elenchi")
    void aPageIsTen() throws IOException {
        assertThat(HistoryAndRecordsService.A_PAGE)
                .as("«10 elementi per pagina»")
                .isEqualTo(10);

        String controller = source(CONTROLLER);
        assertThat(controller.split("HistoryAndRecordsService\\.A_PAGE", -1).length - 1)
                .as("gare e infortuni lo chiedono alla costante invece di scrivere un numero;"
                        + " i record lo fanno dentro al servizio")
                .isGreaterThanOrEqualTo(2);
        assertThat(source(SERVICE))
                .as("e la costante e' quella che entra nelle PageRequest")
                .contains("PageRequest.of(Math.max(0, page), A_PAGE)")
                .contains("Math.max(0, page) * A_PAGE");
    }

    /**
     * Lo storico delle gare non è più la finestra della home.
     *
     * <p>Era {@code forTheDashboard} filtrata sulle passate: sessanta giorni indietro, perché quella
     * query risponde a «cosa arriva». Usata per «cosa hai fatto», nascondeva ogni gara più vecchia
     * di due mesi — e non lo diceva.
     */
    @Test
    @DisplayName("lo storico delle gare ha una query sua, senza finestra e dalla piu' recente")
    void racesHaveTheirOwnQuery() throws IOException {
        assertThat(source(CONTROLLER))
                .as("la pagina chiede lo storico, non la finestra della home")
                .contains("events.pastRaces(")
                .doesNotContain("events.forTheDashboard(");

        String repo = source(Path.of(
                "src/main/java/app/hybrx/repository/AthleteEventRepository.java"));
        assertThat(repo)
                .as("passate, del tipo giusto, dalla piu' recente e una pagina per volta")
                .contains("findByUserIdAndEventOnLessThanAndKindInOrderByEventOnDesc")
                .contains("Pageable page")
                .as("e il conteggio, senza il quale il pager non sa se c'e' una pagina dopo")
                .contains("countByUserIdAndEventOnLessThanAndKindIn");
    }

    /**
     * <b>Quello che il coach legge non è paginato.</b> Nessuno dei due metodi prende un numero di
     * pagina, e la finestra che usano è una decisione loro — quella sì, dichiarata. Dei due, oggi
     * riempie il prompt solo {@code forThePrompt}: {@code openInjuries} non ha chiamanti, e gli
     * infortuni non arrivano al coach (scan di produzione S-059). La prova tiene la forma del
     * metodo per il giorno in cui ci arriveranno.
     */
    @Test
    @DisplayName("quello che va nel prompt non e' paginato")
    void theCoachIsNotPaged() throws IOException {
        String service = source(SERVICE);
        int aperti = service.indexOf("public List<AthleteInjury> openInjuries(UUID userId)");
        assertThat(aperti).as("gli infortuni aperti sono un metodo suo").isGreaterThan(0);
        assertThat(service.substring(aperti, service.indexOf('}', aperti)))
                .as("li legge tutti: nessuna pagina, nessun tetto")
                .doesNotContain("PageRequest")
                .doesNotContain("A_PAGE");

        String events = source(EVENTS);
        int prompt = events.indexOf("public List<String> forThePrompt(UUID userId)");
        assertThat(prompt).as("le date segnate per il prompt").isGreaterThan(0);
        assertThat(events.substring(prompt, events.indexOf("\n    }", prompt)))
                .as("la finestra e' la sua decisione, e non e' una pagina")
                .contains("DAYS_BEHIND")
                .doesNotContain("PageRequest")
                .doesNotContain("A_PAGE");
    }

    /**
     * Una pagina oltre la fine è un indirizzo vecchio, non un errore.
     *
     * <p>Succede da solo: si apre la seconda pagina, si cancella una riga, la seconda pagina non
     * esiste più. Un elenco vuoto con un pager che offre «precedenti» è una schermata che sembra
     * rotta; si torna alla prima.
     */
    @Test
    @DisplayName("una pagina che non c'e' piu' riporta alla prima, invece di mostrare il vuoto")
    void aPageBeyondTheEndComesBack() throws IOException {
        String controller = source(CONTROLLER);
        assertThat(controller)
                .contains("if (past.isEmpty() && wanted > 0)")
                .contains("if (rows.isEmpty() && wanted > 0)");
        assertThat(source(SERVICE))
                .as("e sui record, dove le pagine sono una per area")
                .contains("if (from >= rows.size())");
    }
}
