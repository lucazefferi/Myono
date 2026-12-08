package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.CurrentAthlete;
import app.myono.controller.LoadingACards;
import app.myono.controller.ManualActivityController;
import app.myono.security.CurrentUser;
import app.myono.dto.TrainingPlanView;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUserProvider;
import app.myono.dto.AthleteNow;
import app.myono.service.ManualActivityService;
import app.myono.service.TrainingPlanService;
import app.myono.service.WorkoutSessionService;

/**
 * <b>«Registra un allenamento» sceglie la disciplina con le tessere, e la palestra con la scheda fatta</b> (08/12, Luca:
 * «Registra allenamento fa schifo per palestra, intanto devi mettere scelta della disciplina con i box con le immagini come
 * in creazione nuova scheda [...] Poi deve far scegliere la scheda fatta, se non presente scheda mettere comando "carica la
 * scheda che hai fatto" e utente la scriva a mano o la importi»), resa con i template e i messaggi veri e chiesta al
 * controller vero: il nome della vista che il controller rende si risolve, come lo risolve il servlet
 * ({@code src/main/resources/templates/CLAUDE.md}).
 */
class TheManualSheetAsksForTheCardTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final AthleteNow NOW = new AthleteNow(ROME, LocalDate.of(2026, 12, 8), LocalTime.of(18, 0));

    private final TrainingPlanService plans = mock(TrainingPlanService.class);
    private final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    private final MockMvc mvc;

    TheManualSheetAsksForTheCardTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(NOW);
        when(workouts.lastDoneByPlan(any())).thenReturn(Map.of());
        mvc = MockMvcBuilders.standaloneSetup(new ManualActivityController(mock(ManualActivityService.class), current,
                athlete, plans, workouts)).build();
    }

    private static TrainingPlanView gym(String name, boolean myono) {
        TrainingPlanView shape = GymPages.forzaA();
        return new TrainingPlanView(UUID.randomUUID(), name, null, shape.exercises(), shape.totalSets(), SportType.STRENGTH,
                List.of(), myono);
    }

    /** Le schede come le chiede il foglio, rese con il nome della vista che il controller dà. */
    private String cards(String chosen, String back) throws Exception {
        var request = get("/activities/manual/schede").param("back", back);
        if (chosen != null) request = request.param("scelta", chosen);
        MvcResult result = mvc.perform(request).andReturn();
        assertThat(result.getModelAndView()).isNotNull();
        return TemplatePages.view(result.getModelAndView().getViewName(), new HashMap<>(result.getModelAndView().getModel()));
    }

    @Test
    @DisplayName("la disciplina sono le tessere di «Nuovo piano», con la foto, una per disciplina e «Altro»; la tendina non c'è più")
    void theDisciplineIsTiles() {
        String sheet = TemplatePages.element(TemplatePages.view("fragments/manual-activity :: manualActivity",
                new HashMap<>()), "id=\"manual-sheet\"");
        for (SportType sport : SportType.declarable()) {
            assertThat(sheet).as(sport.name()).containsPattern("<label class=\"plan-tile\" data-sport=\""
                    + sport.name().toLowerCase(java.util.Locale.ROOT) + "\">\\s*<input type=\"radio\" name=\"sport\" value=\""
                    + sport.name() + "\"");
        }
        assertThat(sheet).contains("data-sport=\"other\"").contains("value=\"OTHER\"")
                .doesNotContain("<select id=\"manual-sport\"").doesNotContain("name=\"areas\"")
                .as("nessuna scelta di partenza").doesNotContainPattern("name=\"sport\"[^>]*checked");
        assertThat(sheet).as("le schede arrivano scelta la palestra")
                .contains("data-manual-cards-url=\"/activities/manual/schede?");
    }

    @Test
    @DisplayName("le schede piene, mie e di Myono, con il filtro fuori dal modulo, la scelta spuntata e «+ Un'altra scheda»")
    void theCardsAreTheFilledOnes() throws Exception {
        TrainingPlanView mine = gym("Spinta", false);
        TrainingPlanView myono = gym("Busto di Myono", true);
        TrainingPlanView empty = new TrainingPlanView(UUID.randomUUID(), "Vuota", null, List.of(), 0);
        TrainingPlanView run = new TrainingPlanView(UUID.randomUUID(), "Ripetute", null, GymPages.forzaA().exercises(), 3,
                SportType.RUNNING, List.of(), false);
        when(plans.library(ATHLETE)).thenReturn(List.of(mine, empty, myono, run));

        String page = cards(myono.id().toString(), "/sessions");

        assertThat(page).contains("Spinta").contains("Busto di Myono")
                .as("una scheda vuota non si registra, e una di corsa non è della palestra")
                .doesNotContain("Vuota").doesNotContain("Ripetute");
        assertThat(page).containsPattern("<input type=\"radio\" name=\"planId\" value=\"" + myono.id() + "\" checked")
                .doesNotContainPattern("value=\"" + mine.id() + "\" checked");
        assertThat(page).contains("data-origin=\"mine\"").contains("data-origin=\"app\"")
                .as("il filtro non parte con il modulo del foglio")
                .containsPattern("name=\"manual-card-origin\" form=\"manual-card-filter\"");
        assertThat(page).contains("data-manual-load").doesNotContain("data-manual-no-card")
                .contains("/activities/manual/carica?strada=mano&amp;back=/sessions")
                .contains("/activities/manual/carica?strada=foto&amp;back=/sessions")
                .contains("/css/live.css");
    }

    @Test
    @DisplayName("senza schede piene: «Carica la scheda che hai fatto», a mano o da una foto")
    void withoutACardItSaysLoadIt() throws Exception {
        when(plans.library(ATHLETE)).thenReturn(List.of(new TrainingPlanView(UUID.randomUUID(), "Vuota", null, List.of(), 0)));

        String page = cards(null, null);

        assertThat(page).contains("data-manual-no-card").contains("Carica la scheda che hai fatto")
                .doesNotContain("data-manual-card-list").doesNotContain("name=\"planId\"")
                .contains("/activities/manual/carica?strada=mano&amp;back=/dashboard");
    }

    /**
     * Chi esce dal foglio per caricare la scheda ci torna con quella scheda scelta, una volta sola, e solo se non è passata
     * mezz'ora: una creazione lasciata a metà non deve fare di una scheda fatta la settimana dopo un viaggio al foglio.
     */
    @Test
    @DisplayName("caricata la scheda, si torna nel foglio con la palestra e la scheda scelte, una volta sola")
    void aCardMadeFromTheSheetComesBackToIt() throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult going = mvc.perform(get("/activities/manual/carica").param("strada", "foto").param("back", "/sessions")
                .session(session)).andReturn();
        assertThat(going.getResponse().getRedirectedUrl()).isEqualTo("/plans/new?sport=STRENGTH&strada=foto#foto");

        UUID card = UUID.randomUUID();
        var redirect = new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();
        assertThat(LoadingACards.back(session, card, redirect)).contains("/sessions?inserisci#manual-sheet");
        var typed = (app.myono.dto.ManualActivityForm) redirect.getFlashAttributes().get("manualTyped");
        assertThat(typed.sport()).isEqualTo("STRENGTH");
        assertThat(typed.chosePlan(card)).isTrue();
        assertThat(LoadingACards.back(session, card, redirect)).as("una volta sola").isEmpty();

        mvc.perform(get("/activities/manual/carica").param("strada", "mano").session(session));
        session.setAttribute("manualLoadingACard", LoadingACards.since(Instant.now().minusSeconds(31 * 60)));
        assertThat(LoadingACards.back(session, card, redirect)).as("dopo mezz'ora no").isEmpty();
        assertThat(LoadingACards.back(new MockHttpSession(), card, redirect)).as("senza il foglio no").isEmpty();
    }
}
