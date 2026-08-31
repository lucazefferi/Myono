package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La presa per trascinare una seduta sta a destra.
 *
 * <p>Segnalato con le prese cerchiate una per una: <i>"i comandi per spostare i giorni devono stare
 * a destra non a sinistra"</i>. E' anche il lato su cui le mettono le liste riordinabili dei
 * telefoni, quindi e' dove un pollice le cerca gia'.
 *
 * <p>Spostata nel documento e non con {@code order}: la riga va a capo quando "gestisci" si apre, e
 * un ordine visivo diverso da quello del documento avrebbe mandato la presa dopo il corpo aperto,
 * cioe' da sola su una seconda riga. Resta comunque dopo la casella di spunta, perche' il
 * combinatore {@code ~} guarda solo in avanti.
 */
class AgendaGripSideTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("la presa viene dopo il nome della seduta e dopo \"gestisci\"")
    void theGripComesLast() throws IOException {
        String page = read(PAGE);

        int main = page.indexOf("class=\"agenda-item-main\"");
        int manage = page.indexOf("class=\"agenda-manage\"");
        int grip = page.indexOf("class=\"agenda-grip\"");

        assertThat(main).isGreaterThan(0);
        assertThat(grip).as("dopo il nome della seduta").isGreaterThan(main);
        assertThat(grip).as("e dopo \"gestisci\", cioe' all'estremita' destra").isGreaterThan(manage);
        assertThat(grip)
                .as("ma prima del corpo che si apre, altrimenti finisce da sola sulla riga sotto")
                .isLessThan(page.indexOf("class=\"agenda-manage-body\""));
    }

    /**
     * La casella di spunta deve restare prima dell'etichetta e del corpo: e' lei ad aprirli, con
     * "~", che guarda solo in avanti. Spostare la presa non poteva rompere questo, e questo controllo
     * e' qui perche' il prossimo spostamento non lo faccia.
     */
    @Test
    @DisplayName("la casella che apre \"gestisci\" viene prima di quello che apre")
    void theToggleStillPrecedesWhatItOpens() throws IOException {
        String page = read(PAGE);

        int toggle = page.indexOf("class=\"agenda-manage-toggle\"");
        assertThat(toggle).isGreaterThan(0);
        assertThat(toggle).isLessThan(page.indexOf("class=\"agenda-manage\""));
        assertThat(toggle).isLessThan(page.indexOf("class=\"agenda-manage-body\""));
    }

    /**
     * I puntini li disegna il foglio di stile.
     *
     * <p>Il contenuto di uno pseudo-elemento non fa parte del documento, quindi sotto il dito non
     * c'e' testo che una pressione lunga possa selezionare - il gesto che apriva "Copia | Cerca con
     * Google" sopra la settimana mentre il trascinamento andava avanti sotto. La presa della
     * proposta lo faceva gia'; questa lo faceva scrivendo il carattere nel markup.
     */
    @Test
    @DisplayName("i puntini vengono dal foglio di stile, non dal documento")
    void theDotsAreDrawnRatherThanWritten() throws IOException {
        assertThat(read(PAGE))
                .contains("<span class=\"agenda-grip\" aria-hidden=\"true\"></span>");
        assertThat(read(CSS))
                .as("la libreria delle schede si e' aggiunta alla stessa regola invece di copiarla")
                .contains(".agenda-grip::before,\n.plan-grip::before { content: \"\\28FF\"; }")
                .contains(".proposal-grip::before { content: \"\\28FF\"; }");
    }
}
