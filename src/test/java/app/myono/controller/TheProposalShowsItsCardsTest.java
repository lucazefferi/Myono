package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCardDrafts;
import app.myono.service.PlanProposals;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

/**
 * Myono's gym cards are in the proposal of the plan (16/12, Luca: <i>«Le schede che devono essere subito alla proposta,
 * animazione di creazione piano»</i>; until then they were written only at the yes, and the proposal said so in a sentence):
 * while they are written the proposal is the waiting screen, then it shows them, and the yes saves the ones shown.
 */
class TheProposalShowsItsCardsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final PlanBookService book = mock(PlanBookService.class);
    private final PlanProposals proposals = mock(PlanProposals.class);
    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final GymBuilder gymBuilder = mock(GymBuilder.class);
    private final MockHttpSession session = new MockHttpSession();
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    /** The jobs wait here until the test lets them run: the model is slow, and the page must wait for it. */
    private final List<Runnable> queued = new ArrayList<>();
    private final PlanBookController controller;
    private final GymDraft cards = GymDraft.of(List.of(new GymCard("Gambe A", java.time.DayOfWeek.MONDAY, null, List.of())));

    TheProposalShowsItsCardsTest() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        when(programme.isAvailable()).thenReturn(true);
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new app.myono.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"),
                java.time.LocalDate.of(2026, 12, 1), java.time.LocalTime.NOON));
        controller = new PlanBookController(book, programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class, org.mockito.Mockito.RETURNS_DEEP_STUBS), currentUser, athlete,
                new RateLimiter(), 30, mock(app.myono.service.OnboardingService.class), gymBuilder,
                mock(app.myono.service.WeekAvailabilityService.class), null, proposals);
        controller.draftCardsWith(new PlanCardDrafts(queued::add));
        PlanBookService.Outcome created = new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0);
        when(proposals.propose(any(), any(), any(), any())).thenReturn(new PlanProposals.Proposal(created, null, List.of()));
        when(proposals.outcomeOf(any(), any())).thenReturn(created);
        when(book.create(any(), any())).thenReturn(created);
        when(gymBuilder.draftForAPlan(eq(ATHLETE), anyInt(), any(), any())).thenReturn(cards);
        when(gymBuilder.saveForAPlan(ATHLETE, cards)).thenReturn(List.of(UUID.randomUUID()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void send() {
        controller.save("IMPROVE_SPORT", "Forza", "STRENGTH", null, "settimane", "8", null, null, null, null, null,
                null, (short) 3, null, null, null, null, null, null, "nuove", null, null, null, null, Map.of(),
                Locale.ITALIAN, new RedirectAttributesModelMap());
    }

    private void runTheJobs() {
        List<Runnable> now = new ArrayList<>(queued);
        queued.clear();
        now.forEach(Runnable::run);
    }

    @Test
    @DisplayName("while Myono writes the cards the proposal waits with the plan's screen, then shows them")
    void theProposalWaitsForTheCardsThenShowsThem() {
        send();
        assertThat(queued).as("the cards start with «Visiona proposta del piano»").hasSize(1);

        var waiting = new ExtendedModelMap();
        assertThat(controller.proposal(session, Locale.ITALIAN, waiting, new RedirectAttributesModelMap()))
                .isEqualTo("training/plan-proposal-wait");
        assertThat(waiting.getAttribute("planWait")).isEqualTo(true);
        assertThat(waiting.getAttribute("planCardNow")).as("«Scrivo la scheda 1»").isEqualTo(1);
        assertThat(waiting.getAttribute("otherReady")).as("no running card in this plan").isEqualTo(List.of());
        assertThat(waiting.getAttribute("readyOffset")).isEqualTo(0);
        var polled = new MockHttpServletResponse();
        var writing = new ExtendedModelMap();
        assertThat(controller.proposalCards(null, null, null, session, writing, polled))
                .isEqualTo("training/plan-proposal-wait :: polled");
        assertThat(writing.getAttribute("planFinal")).isNull();

        runTheJobs();
        var last = new ExtendedModelMap();
        assertThat(controller.proposalCards(null, null, null, session, last, new MockHttpServletResponse()))
                .as("the cards are there: «Scrivo il piano di allenamento» before the proposal")
                .isEqualTo("training/plan-proposal-wait :: polled");
        assertThat(last.getAttribute("planFinal")).isEqualTo(true);
        // Luca, 18/12: «quando una scheda è pronta fai apparire un mini taccuino [...] "scheda 1 pronta" [...] e alla fine
        // "piano pronto"». The poll says how many notebooks the page already has; the answer adds only the new ones.
        assertThat(writing.getAttribute("readyFrom")).isEqualTo(1);
        assertThat(writing.getAttribute("readyTo")).as("nothing ready while it is written").isEqualTo(0);
        assertThat(last.getAttribute("readyFrom")).isEqualTo(1);
        assertThat(last.getAttribute("readyTo")).as("the three gym cards of the plan are ready").isEqualTo(3);
        var reload = new MockHttpServletResponse();
        assertThat(controller.proposalCards("", null, null, session, new ExtendedModelMap(), reload)).isNull();
        assertThat(reload.getHeader("HX-Refresh")).isEqualTo("true");

        var shown = new ExtendedModelMap();
        assertThat(controller.proposal(session, Locale.ITALIAN, shown, new RedirectAttributesModelMap()))
                .isEqualTo("training/plan-proposal");
        assertThat(shown.getAttribute("planCards")).isEqualTo(cards);
        verify(proposals).propose(eq(ATHLETE), any(), eq(cards), eq(Locale.ITALIAN));
        verify(proposals, times(2).description("one plan per page: the wait's and this one")).propose(any(), any(), any(), any());
        assertThat(queued).as("opened again, the proposal does not pay for the cards twice").isEmpty();
        controller.proposal(session, Locale.ITALIAN, new ExtendedModelMap(), new RedirectAttributesModelMap());
        assertThat(queued).isEmpty();
        verify(gymBuilder, times(1)).draftForAPlan(eq(ATHLETE), anyInt(), any(), any());
    }

    /** The cards are a job only once the plan can be created: a proposal that is refused pays the coach for nothing (23/12). */
    @Test
    @DisplayName("a proposal that is refused does not start the cards")
    void aRefusedProposalStartsNoCards() {
        send();
        queued.clear();
        // The job is gone, as after a restart: the page would start it again.
        controller.draftCardsWith(new PlanCardDrafts(queued::add));
        when(proposals.propose(any(), any(), any(), any())).thenReturn(new PlanProposals.Proposal(
                new PlanBookService.Outcome(null, "trainingPlan.error.cards", null, 0, 0, 0), null, List.of()));

        assertThat(controller.proposal(session, Locale.ITALIAN, new ExtendedModelMap(), new RedirectAttributesModelMap()))
                .startsWith("redirect:");
        assertThat(queued).as("no job for a plan that is not there").isEmpty();
    }

    @Test
    @DisplayName("the yes saves the cards the proposal showed, and does not ask the model again")
    void theYesSavesTheCardsShown() {
        send();
        runTheJobs();
        controller.proposal(session, Locale.ITALIAN, new ExtendedModelMap(), new RedirectAttributesModelMap());

        assertThat(controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap()))
                .startsWith("redirect:/piani/" + PLAN);
        verify(gymBuilder).saveForAPlan(ATHLETE, cards);
        verify(gymBuilder, never()).writeForAPlan(any(), anyInt(), any(), any());
        verify(book).attachMyonoCards(eq(ATHLETE), eq(PLAN), any());
    }

    /**
     * Luca, 18/12: <i>«alla proposta piano se clicco "cambia qualcosa" torna all'inizio ma io volevo solo rifare le schede,
     * aggiungi comando "modifica solo le schede palestra" quando c'è palestra nel piano»</i>. The cards are written again from
     * the ones shown and the words, the rest of the proposal stays, and the proposal waits for them as the first time.
     */
    @Test
    @DisplayName("«Rifai solo le schede palestra»: the cards again, from the ones shown and the words; the rest stays")
    void theCardsAreWrittenAgainAlone() {
        GymDraft again = GymDraft.of(List.of(new GymCard("Parte bassa", java.time.DayOfWeek.MONDAY, null, List.of())));
        when(gymBuilder.revise(eq(ATHLETE), any(), eq(cards.cards()), eq("metti lo stacco"))).thenReturn(again);
        send();
        runTheJobs();
        controller.proposal(session, Locale.ITALIAN, new ExtendedModelMap(), new RedirectAttributesModelMap());

        assertThat(controller.redoCards("  metti lo stacco  ", session)).isEqualTo("redirect:/piani/proposta");
        assertThat(queued).as("one job, the new cards").hasSize(1);
        assertThat(controller.proposal(session, Locale.ITALIAN, new ExtendedModelMap(), new RedirectAttributesModelMap()))
                .as("the proposal waits for them").isEqualTo("training/plan-proposal-wait");
        runTheJobs();
        var shown = new ExtendedModelMap();
        assertThat(controller.proposal(session, Locale.ITALIAN, shown, new RedirectAttributesModelMap()))
                .isEqualTo("training/plan-proposal");
        assertThat(shown.getAttribute("planCards")).isEqualTo(again);
        assertThat(queued).as("not written a third time").isEmpty();
        verify(gymBuilder, times(1)).draftForAPlan(eq(ATHLETE), anyInt(), any(), any());
        verify(book, never()).create(any(), any());
    }

    @Test
    @DisplayName("the notebooks: a card is ready when its parts are; all of them when the job is done")
    void theCardsReady() {
        var write = app.myono.service.GymProgress.Step.WRITE;
        assertThat(PlanBookController.cardsReady(new app.myono.service.GymProgress.Shown(write, 40, 0, 3), 3, false))
                .isZero();
        assertThat(PlanBookController.cardsReady(new app.myono.service.GymProgress.Shown(write, 60, 2, 3), 3, false))
                .isEqualTo(2);
        assertThat(PlanBookController.cardsReady(new app.myono.service.GymProgress.Shown(write, 50, 1, 2), 1, false))
                .as("one card in two halves: not ready with one half").isZero();
        assertThat(PlanBookController.cardsReady(new app.myono.service.GymProgress.Shown(write, 90, 1, 2), 3, true))
                .as("done: every card").isEqualTo(3);
    }

    @Test
    @DisplayName("«Scrivo la scheda N»: the parts written together count towards the cards, never past the last")
    void theScreenSaysWhichCard() {
        assertThat(PlanBookController.cardNow(new app.myono.service.GymProgress.Shown(
                app.myono.service.GymProgress.Step.WRITE, 40, 0, 3), 3)).isEqualTo(1);
        assertThat(PlanBookController.cardNow(new app.myono.service.GymProgress.Shown(
                app.myono.service.GymProgress.Step.WRITE, 60, 2, 3), 3)).isEqualTo(3);
        assertThat(PlanBookController.cardNow(new app.myono.service.GymProgress.Shown(
                app.myono.service.GymProgress.Step.WRITE, 90, 3, 3), 3)).isEqualTo(3);
        assertThat(PlanBookController.cardNow(new app.myono.service.GymProgress.Shown(
                app.myono.service.GymProgress.Step.WRITE, 50, 1, 2), 1)).as("one card in two halves").isEqualTo(1);
    }
}
