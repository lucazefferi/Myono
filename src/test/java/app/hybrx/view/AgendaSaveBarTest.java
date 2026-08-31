package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Spostare una seduta non ricarica piu' la pagina.
 *
 * <p>Segnalato cosi': <i>"ora spostando una sessione automaticamente ricarica la pagina, non va
 * bene. Metti un bottone in sovraimpressione fisso, piccolo in basso al centro con scritto salva
 * modifiche"</i>.
 *
 * <p>Ogni trascinamento spediva il modulo della seduta spostata, quindi riorganizzare quattro sedute
 * erano quattro caricamenti di pagina, ognuno dei quali riportava in cima chi era a meta' della
 * settimana. Adesso il trascinamento riscrive un campo e basta, e parte tutto insieme quando si
 * preme salva - la stessa forma che la settimana proposta ha sempre avuto.
 */
class AgendaSaveBarTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/PlannedSessionController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Comments name the mistake being avoided, so a search over the raw file matches the cure. */
    private static String withoutComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?s)<!--.*?-->", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    /**
     * Il campo per ogni seduta, agganciato al modulo per id.
     *
     * <p>Agganciato e non annidato: ogni seduta porta gia' il proprio modulo per spostarla a mano, e
     * un modulo dentro un modulo il browser lo scarta - il salvataggio partirebbe senza nessun
     * giorno dentro.
     */
    @Test
    @DisplayName("ogni seduta porta il giorno in cui finira', legato al modulo del salva")
    void everySessionCarriesItsDay() throws IOException {
        String page = withoutComments(read(PAGE));

        assertThat(page).contains("class=\"agenda-day-field\" form=\"agenda-moves\"");
        assertThat(page).contains("th:name=\"'day-' + ${booked.id()}\"");
        assertThat(page)
                .as("lo stesso nome di campo della settimana proposta, cosi' il server ne legge uno")
                .contains("th:name=\"'day-' + ${suggested.id()}\"");
    }

    @Test
    @DisplayName("il salva e' un bottone fisso in basso al centro, nascosto finche' non serve")
    void theSaveBarIsFixedAndHidden() throws IOException {
        String page = withoutComments(read(PAGE));
        String css = read(CSS);

        assertThat(page).contains(
                "<form id=\"agenda-moves\" class=\"agenda-save\" th:action=\"@{/planned/move}\""
                + " method=\"post\" hidden>");
        assertThat(page).contains("th:text=\"#{planned.saveMoves}\"");
        assertThat(page)
                .as("e accanto l'avviso, perche' finche' la barra e' li' lo schermo e il salvato"
                        + " non dicono la stessa cosa")
                .contains("class=\"agenda-save-warn\"")
                .contains("th:text=\"#{planned.unsavedMoves}\"");

        int rule = css.indexOf(".agenda-save {");
        assertThat(rule).as("la barra ha una regola sua").isGreaterThan(0);
        String block = css.substring(rule, css.indexOf('}', rule));
        assertThat(css)
                .as("piccolo e discreto: nessun colore addosso al testo, solo il pallino")
                .contains(".agenda-save-warn {")
                .contains(".agenda-save-dot {");
        assertThat(block)
                .contains("position: fixed")
                .contains("left: 50%")
                .contains("transform: translateX(-50%)")
                .as("sollevata sopra la barra rapida, come il torna-in-fondo della chat")
                .contains("var(--bar-h)");
    }

    /**
     * La cosa che il bug era: il modulo della seduta spedito al rilascio.
     *
     * <p>Cercata sul file senza commenti perche' il commento sopra al blocco racconta proprio quel
     * comportamento, al passato.
     */
    @Test
    @DisplayName("il trascinamento non spedisce niente: scopre il salva")
    void theDropDoesNotSubmit() throws IOException {
        String js = withoutComments(read(JS));

        int module = js.indexOf("document.querySelector('.agenda-week')");
        assertThat(module).as("il modulo della settimana prenotata").isGreaterThan(0);
        String block = js.substring(module);

        assertThat(block)
                .as("nessun invio al rilascio: era form.requestSubmit()")
                .doesNotContain("form.requestSubmit");
        assertThat(block)
                .contains("somethingToSave()")
                .as("e il giorno finisce nel campo che il salva spedisce")
                .contains(".agenda-day-field");
    }

    /**
     * Al salvataggio arrivano tutte le sedute della settimana, non solo quelle spostate: la pagina
     * non sa quali sono state toccate e non deve saperlo. Chi era gia' sul suo giorno esce subito,
     * quindi non finisce nel log, non butta la cache e non conta come spostamento.
     */
    @Test
    @DisplayName("una seduta gia' sul suo giorno non e' uno spostamento")
    void movingToTheSameDayCostsNothing() throws IOException {
        String service = withoutComments(read(
                Path.of("src/main/java/app/hybrx/service/PlannedSessionService.java")));

        assertThat(service).contains("if (day.equals(session.getPlannedOn())) {");
        int check = service.indexOf("if (day.equals(session.getPlannedOn())) {");
        assertThat(check)
                .as("prima dello spostamento, del log e dell'invalidazione")
                .isLessThan(service.indexOf("session.moveTo(day);"));
        assertThat(service)
                .as("una richiesta rifiutata non ferma le altre")
                .contains("firstProblem = firstProblem == null ? errorKey : firstProblem;");
    }

    @Test
    @DisplayName("un post solo raccoglie tutti gli spostamenti")
    void oneEndpointTakesTheLot() throws IOException {
        String controller = withoutComments(read(CONTROLLER));

        assertThat(controller).contains("@PostMapping(\"/planned/move\")");
        assertThat(controller)
                .as("legge i campi con lo stesso lettore della settimana proposta")
                .contains("planned.moveAll(currentUserProvider.get().id(), daysIn(fields))");
        assertThat(controller)
                .as("lo spostamento singolo resta, ed e' la strada di chi non ha JavaScript")
                .contains("@PostMapping(\"/planned/{sessionId}/move\")");
    }
}
