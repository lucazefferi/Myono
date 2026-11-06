package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * La corsa dal vivo dalla home (lotto 1b dei moduli in esecuzione, Luca 10/10), sulla home resa con il controller vero.
 *
 * <p>«Inizia» nella carta di una corsa (dal 06/11 un modulo della seduta, anche di un altro giorno); e la riga
 * della corsa non salvata sul telefono, che nasce nascosta (la mostra run.js) e porta l'impronta dell'atleta <b>dentro al
 * contenuto della pagina</b>: uno scambio senza ricarica sostituisce il contenuto e non la testata, e un'impronta nella
 * testata sarebbe rimasta quella dell'account di prima (revisione di sicurezza del lotto 1b).
 */
class TheRunStartsFromTheHomeTest {

    private static PlannedSessionView run(LocalDate day, SessionKind kind) {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, day, null, new BigDecimal("8.0"), null, null,
                null, null, PlannedStatus.PLANNED, null, null, kind);
    }

    private static String home(PlannedSessionView... sessions) throws Exception {
        HomePages pages = new HomePages();
        when(pages.planned.next(any())).thenReturn(List.of(sessions));
        when(pages.planned.plannedBetween(any(), any(), any())).thenReturn(List.of(sessions));
        return pages.render(Map.of());
    }

    /**
     * Dal 06/11 «Inizia l'attività» è un modulo della seduta (l'ultima casella), e dove porta - la corsa dal vivo con la
     * seduta e il ritorno alla home, «Scegli la scheda» della palestra - lo decide il controller
     * ({@code EveryPlannedSessionStartsTest}). Qui la carta: il modulo, il ritorno alla home, e niente domanda oggi.
     */
    @Test
    @DisplayName("la corsa libera di oggi ha «Inizia» nella sua carta, verso la seduta e con il ritorno alla home")
    void todaysFreeRunHasStart() throws Exception {
        PlannedSessionView easy = run(BodyPages.NOW.today(), SessionKind.EASY_RUN);
        String card = TemplatePages.element(home(easy), "class=\"week-today\"");
        String start = TemplatePages.element(card, "class=\"agenda-cell-start\"");
        assertThat(start).contains("action=\"/planned/" + easy.id() + "/inizia\"")
                .contains("name=\"da\" value=\"home\"").contains("Inizia l&#39;attività")
                .as("oggi non chiede niente").doesNotContain("data-confirm");
        assertThat(card).as("un modulo normale: la corsa si apre intera, con il permesso della posizione")
                .doesNotContain("hx-post=\"/planned");
    }

    @Test
    @DisplayName("la palestra di oggi senza scheda ha «Inizia l'attivita'» anche lei")
    void todaysGymWithoutAPlanOpensTheChoice() throws Exception {
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, BodyPages.NOW.today(),
                null, null, null, null, null, null, PlannedStatus.PLANNED, null, null, null);
        String card = TemplatePages.element(home(gym), "class=\"week-today\"");
        assertThat(card).contains("action=\"/planned/" + gym.id() + "/inizia\"").contains("Inizia l&#39;attività");
    }

    @Test
    @DisplayName("la corsa di domani si inizia chiedendo prima; una gara non si inizia")
    void tomorrowAsksAndARaceDoesNotStart() throws Exception {
        PlannedSessionView tomorrow = run(BodyPages.NOW.today().plusDays(1), SessionKind.EASY_RUN);
        String main = home(tomorrow);
        assertThat(main).contains("action=\"/planned/" + tomorrow.id() + "/inizia\"")
                .containsPattern("data-confirm=\"Questa seduta è di [a-zì]+: iniziandola adesso passa a oggi.\"");
        PlannedSessionView race = run(BodyPages.NOW.today(), SessionKind.RACE);
        assertThat(home(race)).doesNotContain("/planned/" + race.id() + "/inizia");
    }

    @Test
    @DisplayName("«Inizia un allenamento» fra la carta di oggi e «In programma», verso la scelta")
    void theHomeStartsAWorkout() throws Exception {
        // Luca, 11/10, cerchiando il posto sulla home: «un bottone qua di collegamenti rapidi a inizia un allenamento».
        String main = home();

        String start = TemplatePages.element(main, "class=\"home-start-workout\"");
        assertThat(start).contains("href=\"/allenamento\"").contains(">Inizia un allenamento<");
        assertThat(main.indexOf("class=\"home-start-workout\"")).as("sotto la carta di oggi")
                .isGreaterThan(main.indexOf("id=\"sezione-oggi\""))
                .isLessThan(main.indexOf("id=\"sezione-programma\""));
    }

    @Test
    @DisplayName("la riga della corsa non salvata nasce nascosta, con l'impronta dell'atleta dentro al contenuto")
    void theUnsavedRunRowIsInTheContent() throws Exception {
        String main = home();

        String row = TemplatePages.element(main, "data-live-draft-home");
        assertThat(row).contains("hidden").containsPattern("data-draft-owner=\"[0-9a-f]{32}\"")
                .contains("href=\"/allenamento/corsa\"").contains("Torna alla corsa");
        assertThat(main).as("run.js sulla home, per la riga").contains("src=\"/js/run.js\"");
    }
}
