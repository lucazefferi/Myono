package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.LiveIntervals;
import app.myono.dto.RunSteps;
import app.myono.dto.UniformBlocks;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.LiveWorkoutService;
import app.myono.service.PlannedSessionService;
import app.myono.service.TrainingPlanService;
import app.myono.dto.WorkoutStart;
import app.myono.util.RateLimiter;
import app.myono.view.GymPages;

/**
 * Luca, 12/10, con le catture: <i>«Quando creo una scheda per ripetute [...] non mi rimanda alla corretta schermata di
 * esecuzione ma me la fa eseguire come una scheda palestra. Risolvi.»</i> «Esegui» su un'attivita' di corsa o di trail
 * porta alle ripetute dal vivo; il tracker resta per il tapis roulant (tracker=1). E il salvataggio delle ripetute legge
 * il corpo severo come quello della corsa.
 */
class AnActivityOfRunningRunsLiveTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static LiveIntervals intervals(UUID planId) {
        TrainingPlan plan = UniformBlocks.fourByThousand(ATHLETE, SportType.RUNNING);
        return new LiveIntervals(planId, plan.getName(), SportType.RUNNING, RunSteps.of(plan).orElseThrow());
    }

    @Test
    @DisplayName("«Esegui» su un'attivita' di corsa apre le ripetute dal vivo, senza scrivere niente; tracker=1 il tracker")
    void executeOpensTheLiveIntervals() {
        GymPages.Server server = new GymPages.Server();
        UUID planId = UUID.randomUUID();
        when(server.plans.liveIntervals(GymPages.ATHLETE, planId)).thenReturn(Optional.of(intervals(planId)));

        assertThat(server.controller.execute(planId, null, null, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/allenamento/ripetute?scheda=" + planId);
        verify(server.sessions, never()).start(any(), any());
        assertThat(server.controller.execute(planId, null, "home", new RedirectAttributesModelMap()))
                .as("dalla carta di oggi si torna alla home").isEqualTo("redirect:/allenamento/ripetute?scheda=" + planId + "&da=home");
        assertThat(server.controller.execute(planId, null, "https://evil.example", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/allenamento/ripetute?scheda=" + planId);

        UUID sessionId = UUID.randomUUID();
        when(server.sessions.start(GymPages.ATHLETE, planId)).thenReturn(WorkoutStart.started(sessionId));
        assertThat(server.controller.execute(planId, "1", "home", new RedirectAttributesModelMap()))
                .as("Senza GPS, sul tapis roulant").isEqualTo("redirect:/sessions/" + sessionId);
    }

    /**
     * Da «Scegli la scheda» la carta apre la scheda (26/10), e un'attivita' di corsa si esegue da li': la X delle ripetute
     * torna alla scheda, da dove si e' partiti. {@code da=allenamento} lo mandava il modulo di INIZIA, che non c'e' piu':
     * una pagina rimasta aperta da prima del rilascio torna alla scheda anche lei. Un rifiuto («hai gia' un allenamento in
     * corso») torna a «Scegli la scheda», che dice quale e porta dentro.
     */
    @Test
    @DisplayName("da «Scegli la scheda» si entra nella scheda: la X delle ripetute torna li', i rifiuti alla scelta")
    void fromTheChoiceTheIntervalsComeBackToThePlan() {
        GymPages.Server server = new GymPages.Server();
        UUID planId = UUID.randomUUID();
        when(server.plans.liveIntervals(GymPages.ATHLETE, planId)).thenReturn(Optional.of(intervals(planId)));
        assertThat(server.controller.execute(planId, null, "allenamento", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/allenamento/ripetute?scheda=" + planId);

        UUID gym = UUID.randomUUID();
        when(server.sessions.start(GymPages.ATHLETE, gym)).thenReturn(WorkoutStart.blockedBy(
                new app.myono.dto.RunningWorkout(UUID.randomUUID(), "Gambe", java.time.Instant.now(), true)));
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(server.controller.execute(gym, null, null, refused)).isEqualTo("redirect:/allenamento");
        assertThat(refused.getFlashAttributes()).containsKey("workoutAlreadyRunning");

        LiveWorkoutController controller = controller();
        when(plans.liveIntervals(ATHLETE, planId)).thenReturn(Optional.of(intervals(planId)));
        ExtendedModelMap model = new ExtendedModelMap();
        controller.intervals(planId, "allenamento", model);
        assertThat(model.get("leaveUrl")).isEqualTo("/plans/" + planId);
    }

    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final LiveWorkoutService live = mock(LiveWorkoutService.class);
    private final TrainingPlanService plans = mock(TrainingPlanService.class);

    private LiveWorkoutController controller() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "A", Role.USER));
        return new LiveWorkoutController(currentUser, mock(CurrentAthlete.class), mock(PlannedSessionService.class), live,
                plans, mock(app.myono.service.WorkoutSessionService.class), new RateLimiter(),
                mock(app.myono.service.HealthConsentService.class));
    }

    @Test
    @DisplayName("la pagina: la scheda dell'atleta che si corre dal vivo; un'altra torna alla scheda")
    void thePageIsForALivePlanOnly() {
        LiveWorkoutController controller = controller();
        UUID planId = UUID.randomUUID();
        when(plans.liveIntervals(ATHLETE, planId)).thenReturn(Optional.of(intervals(planId)));

        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.intervals(planId, null, model)).isEqualTo("training/live-intervals");
        assertThat(model.get("leaveUrl")).isEqualTo("/plans/" + planId);
        assertThat(model.get("fullScreen")).isEqualTo(true);
        assertThat(model.get("draftOwner")).isEqualTo(LiveWorkoutController.draftOwnerOf(ATHLETE));
        ExtendedModelMap home = new ExtendedModelMap();
        controller.intervals(planId, "home", home);
        assertThat(home.get("leaveUrl")).isEqualTo("/dashboard");

        UUID gym = UUID.randomUUID();
        assertThat(controller.intervals(gym, null, new ExtendedModelMap())).isEqualTo("redirect:/plans/" + gym);
        assertThat(controller.intervals(null, null, new ExtendedModelMap())).as("a scegliere la scheda, sulla corsa")
                .isEqualTo("redirect:/allenamento?sport=RUNNING");
    }

    private static final String GOOD = """
            {"key":"0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b","planId":"0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c",
             "planPrint":"abcdef0123456789","sport":"RUNNING","startedAt":1760100000000,"stoppedAt":1760103000000,
             "movingSeconds":3000,"distanceMeters":10020,"sentAt":1760103010000,"owner":"%s",
             "steps":[{"t":708,"m":2003,"r":null,"g":null},{"t":276,"m":1001,"r":90,"g":null},
                      {"t":null,"m":null,"r":null,"g":null}],"trailSeconds":null,"trailMeters":null}"""
            .formatted(LiveWorkoutController.draftOwnerOf(ATHLETE));

    private static MockHttpServletRequest post(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/allenamento/ripetute");
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    @DisplayName("il corpo delle ripetute si salva: le serie in ordine, un vuoto per una serie non corsa")
    void theRealBodySaves() throws Exception {
        LiveWorkoutController controller = controller();
        UUID sessionId = UUID.randomUUID();
        when(live.saveIntervals(eq(ATHLETE), any(), any(), any()))
                .thenReturn(new LiveWorkoutService.Saved(sessionId, null));

        var response = controller.saveIntervals(post(GOOD));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).containsEntry("redirect", "/sessions/" + sessionId);
        ArgumentCaptor<LiveWorkoutService.IntervalsRun> sent = ArgumentCaptor.forClass(LiveWorkoutService.IntervalsRun.class);
        verify(live).saveIntervals(eq(ATHLETE), sent.capture(), any(), any());
        assertThat(sent.getValue().planPrint()).isEqualTo("abcdef0123456789");
        assertThat(sent.getValue().steps()).containsExactly(new LiveWorkoutService.StepMeasure(708, 2003, null),
                new LiveWorkoutService.StepMeasure(276, 1001, 90), new LiveWorkoutService.StepMeasure(null, null, null));
        assertThat(sent.getValue().run().pauses()).as("le ripetute non hanno pause").isZero();
    }

    @Test
    @DisplayName("un campo in piu', uno in meno, un decimale, una serie nulla o un altro sport: 400, e niente si salva")
    void anythingElseIsRefused() throws Exception {
        LiveWorkoutController controller = controller();
        for (String body : new String[] {
                GOOD.replace("\"sport\":\"RUNNING\"", "\"sport\":\"RUNNING\",\"lat\":45.4"),
                GOOD.replace("\"planPrint\":\"abcdef0123456789\",", ""),
                GOOD.replace("\"t\":708", "\"t\":708.5"),
                GOOD.replace("{\"t\":null,\"m\":null,\"r\":null,\"g\":null}", "null"),
                GOOD.replace("{\"t\":708,\"m\":2003,\"r\":null,\"g\":null}",
                        "{\"t\":708,\"m\":2003,\"r\":null,\"g\":null,\"lon\":10}"),
                GOOD.replace("\"sport\":\"RUNNING\"", "\"sport\":\"CYCLING\"")}) {
            assertThat(controller.saveIntervals(post(body)).getStatusCode().value()).as(body).isEqualTo(400);
        }
        verify(live, never()).saveIntervals(any(), any(), any(), any());
    }

    @Test
    @DisplayName("le ripetute di un altro atleta: 409; un corpo oltre il tetto: 413; una serie impossibile: 422")
    void theOtherAnswersAreTheRunsOnes() throws Exception {
        LiveWorkoutController controller = controller();
        assertThat(controller.saveIntervals(post(GOOD.replace(LiveWorkoutController.draftOwnerOf(ATHLETE),
                LiveWorkoutController.draftOwnerOf(UUID.randomUUID())))).getStatusCode().value()).isEqualTo(409);
        String big = GOOD.replace("\"steps\":[", "\"steps\":[" + "{\"t\":1,\"m\":null,\"r\":null,\"g\":null},".repeat(1500));
        assertThat(controller.saveIntervals(post(big)).getStatusCode().value()).isEqualTo(413);
        when(live.saveIntervals(eq(ATHLETE), any(), any(), any()))
                .thenReturn(new LiveWorkoutService.Saved(null, LiveWorkoutService.Refusal.IMPLAUSIBLE));
        assertThat(controller.saveIntervals(post(GOOD)).getStatusCode().value()).isEqualTo(422);
    }
}
