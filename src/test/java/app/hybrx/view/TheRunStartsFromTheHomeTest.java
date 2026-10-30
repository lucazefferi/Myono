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
 * <p>«Inizia» nella carta di oggi di una corsa libera, verso la corsa con la seduta e il ritorno alla home; e la riga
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

    @Test
    @DisplayName("la corsa libera di oggi ha «Inizia» nella sua carta, verso la corsa con la seduta e il ritorno alla home")
    void todaysFreeRunHasStart() throws Exception {
        PlannedSessionView easy = run(BodyPages.NOW.today(), SessionKind.EASY_RUN);
        String main = home(easy);

        String card = TemplatePages.element(main, "class=\"week-today\"");
        assertThat(card).contains("href=\"/allenamento/corsa?sport=RUNNING&amp;seduta=" + easy.id() + "&amp;da=home\"")
                .contains("Inizia l&#39;attività");
        assertThat(card).as("un collegamento normale: la corsa si apre intera, con il permesso della posizione")
                .doesNotContain("hx-get=\"/allenamento");
    }

    @Test
    @DisplayName("la palestra di oggi senza scheda ha «Inizia l'attivita'» verso «Scegli la scheda», sulla palestra")
    void todaysGymWithoutAPlanOpensTheChoice() throws Exception {
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, BodyPages.NOW.today(),
                null, null, null, null, null, null, PlannedStatus.PLANNED, null, null, null);
        String card = TemplatePages.element(home(gym), "class=\"week-today\"");
        assertThat(card).contains("href=\"/allenamento?sport=STRENGTH\"").contains("Inizia l&#39;attività");
    }

    @Test
    @DisplayName("niente «Inizia» su una corsa di qualita' di oggi, ne' su una corsa di domani")
    void notOnQualityNorTomorrow() throws Exception {
        // Il collegamento della corsa, e non «da=home» ovunque: dal 30/10 lo storico del cibo chiede /diet/storico?da=home.
        assertThat(home(run(BodyPages.NOW.today(), SessionKind.QUALITY))).doesNotContain("/allenamento/corsa?");
        assertThat(home(run(BodyPages.NOW.today().plusDays(1), SessionKind.EASY_RUN))).doesNotContain("/allenamento/corsa?");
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
