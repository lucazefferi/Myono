package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /goals} è la pagina 18 del mock quanto alla testata, e resta quella di prima nel resto (taglio 6,
 * 26/09).
 *
 * <p>Davide sulle discipline: *«lascia visualizzazione esattamente così come è ora, semplicemente
 * ingloba le sue sezioni»* e *«deve essere la prima cosa che utente seleziona … ma dopo non gli
 * interessa»*: «La tua settimana tipo» prima, piegata, aperta quando è vuota; gli obiettivi dentro la piega della
 * loro disciplina. Il mock porta gli obiettivi fuori, a riquadri: non si porta (decisione per Davide).
 * La testata esce dalla carta, con la riga vera: gli obiettivi non accendono più le sezioni della home.
 */
class TheGoalsPageTest {

    @Test
    @DisplayName("la testata con la riga vera, «La tua settimana tipo» prima e piegata, il peso, il salva, il disclaimer ultimo")
    void theOrder() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());

        assertThat(page).containsPattern("<header class=\"page-top\">\\s*<h1 class=\"page-title\">Obiettivi</h1>"
                + "\\s*<p class=\"muted\">Per cosa ti alleni: il coach li legge sempre.</p>");
        TheWeightPageReadsLikeTheMockTest.assertInOrder(page, "class=\"page-top\"", "id=\"disciplines\"",
                "id=\"goals-weight\"", "class=\"btn btn-primary mt-24\" type=\"submit\"", "class=\"card disclaimer\"");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(page, "id=\"disciplines\"")))
                .as("chi ha già risposto la trova piegata").doesNotContain("open");
        assertThat(TemplatePages.element(page, "id=\"disciplines\"")).contains("class=\"goal-fold\"")
                .as("il nome della configurazione anche qui (Luca, 03/10)").contains("<span>La tua settimana tipo</span>")
                .doesNotContain("Cosa alleni");
    }

    @Test
    @DisplayName("chi non ha ancora risposto la trova aperta")
    void openWhenEmpty() {
        BodyPages.Goals server = new BodyPages.Goals();
        when(server.users.getDisciplines(BodyPages.ATHLETE)).thenReturn(List.of());

        String page = BodyPages.render("user/goals", server.get().model());

        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(page, "id=\"disciplines\"")))
                .contains("open");
    }
}
