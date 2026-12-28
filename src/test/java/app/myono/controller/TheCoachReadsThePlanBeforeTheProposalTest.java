package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanReview;
import app.myono.dto.PlanReview.Role;
import app.myono.dto.PlanReview.Slot;
import app.myono.dto.PlanWishes.HardRun;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.GymProgress;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCardDrafts;
import app.myono.service.PlanProposals;
import app.myono.service.PlanReviewer;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

/**
 * The coach reads the whole plan before the athlete sees it (28/12, «faglielo leggere al modello»): the proposal waits for it
 * with cards or without, shows the plan as the coach left it, and the yes writes exactly that one.
 */
class TheCoachReadsThePlanBeforeTheProposalTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final PlanReview COACHS = new PlanReview(Map.of(DayOfWeek.SUNDAY, new Slot(SportType.RUNNING, Role.LONG)),
            List.of(HardRun.HILLS));

    private final PlanBookService book = mock(PlanBookService.class);
    private final PlanProposals proposals = mock(PlanProposals.class);
    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final GymBuilder gymBuilder = mock(GymBuilder.class);
    private final PlanReviewer reviewer = mock(PlanReviewer.class);
    private final MockHttpSession session = new MockHttpSession();
    private final List<Runnable> queued = new ArrayList<>();
    private final PlanBookController controller;
    private final GymDraft written = GymDraft.of(List.of(new GymCard("Gambe A", null, "per la corsa", List.of())));
    private final GymDraft corrected = GymDraft.of(List.of(new GymCard("Gambe A", null, null, List.of())));

    TheCoachReadsThePlanBeforeTheProposalTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", app.myono.model.Role.USER));
        when(programme.isAvailable()).thenReturn(true);
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new app.myono.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"),
                java.time.LocalDate.of(2026, 12, 28), java.time.LocalTime.NOON));
        controller = new PlanBookController(book, programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class, org.mockito.Mockito.RETURNS_DEEP_STUBS), currentUser, athlete,
                new RateLimiter(), 30, mock(app.myono.service.OnboardingService.class), gymBuilder,
                mock(app.myono.service.WeekAvailabilityService.class), null, proposals);
        controller.draftCardsWith(new PlanCardDrafts(queued::add));
        controller.readPlansWith(reviewer);
        PlanBookService.Outcome created = new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0);
        when(proposals.propose(any(), any(), any(), any())).thenReturn(new PlanProposals.Proposal(created, null, List.of()));
        when(proposals.outcomeOf(any(), any())).thenReturn(created);
        when(book.create(any(), any())).thenReturn(created);
        when(gymBuilder.draftForAPlan(eq(ATHLETE), anyInt(), any(), any())).thenReturn(written);
        when(gymBuilder.saveForAPlan(any(), any())).thenReturn(List.of(UUID.randomUUID()));
        when(reviewer.reads(any())).thenReturn(true);
        when(reviewer.review(any(), any(), any(), any())).thenReturn(new PlanReviewer.Prepared(corrected, COACHS));
        when(reviewer.review(any(), any(), isNull(), any())).thenReturn(new PlanReviewer.Prepared(null, COACHS));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void send(String sport) {
        controller.save("IMPROVE_SPORT", "Il mio piano", sport, null, "settimane", "8", null, null, null, null, null,
                null, (short) 3, null, null, null, null, null, null, "nuove", null, null, null, null, Map.of(),
                Locale.ITALIAN, new RedirectAttributesModelMap());
    }

    private void runTheJobs() {
        List<Runnable> now = new ArrayList<>(queued);
        queued.clear();
        now.forEach(Runnable::run);
    }

    private String page(ExtendedModelMap model) {
        return controller.proposal(session, Locale.ITALIAN, model, new RedirectAttributesModelMap());
    }

    private PlanBookService.Request written() {
        ArgumentCaptor<PlanBookService.Request> request = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), request.capture());
        return request.getValue();
    }

    @Test
    @DisplayName("con le schede di Myono: la proposta mostra quelle corrette, e il sì scrive il piano del coach")
    void theCardsAndTheWeeksOfTheCoach() {
        send("STRENGTH");
        assertThat(queued).hasSize(1);
        assertThat(page(new ExtendedModelMap())).isEqualTo("training/plan-proposal-wait");
        verify(reviewer, never()).review(any(), any(), any(), any());

        runTheJobs();
        verify(reviewer).review(eq(ATHLETE), any(), eq(written), any());
        ExtendedModelMap shown = new ExtendedModelMap();
        assertThat(page(shown)).isEqualTo("training/plan-proposal");
        assertThat(shown.getAttribute("planCards")).isEqualTo(corrected);
        ArgumentCaptor<PlanBookService.Request> proposed = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(proposals, atLeastOnce()).propose(eq(ATHLETE), proposed.capture(), any(), any());
        assertThat(proposed.getValue().review()).as("le settimane della proposta sono quelle del coach").isEqualTo(COACHS);
        page(new ExtendedModelMap());
        assertThat(queued).as("riaperta, non si rilegge").isEmpty();

        assertThat(controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap()))
                .startsWith("redirect:/piani/" + PLAN);
        assertThat(written().review()).isEqualTo(COACHS);
        verify(gymBuilder).saveForAPlan(ATHLETE, corrected);
        verify(reviewer, times(1)).review(any(), any(), any(), any());
    }

    @Test
    @DisplayName("senza schede da scrivere la proposta aspetta lo stesso il coach, e l'attesa non parla di schede")
    void aPlanWithNoCardsWaitsForTheCoachToo() {
        send("RUNNING");
        assertThat(queued).as("un lavoro anche senza schede").hasSize(1);
        ExtendedModelMap waiting = new ExtendedModelMap();
        assertThat(page(waiting)).isEqualTo("training/plan-proposal-wait");
        assertThat(((GymProgress.Shown) waiting.getAttribute("draftProgress")).step())
                .as("«Scrivo la scheda 1» c'è solo mentre si scrive").isNotEqualTo(GymProgress.Step.WRITE);
        ExtendedModelMap polled = new ExtendedModelMap();
        assertThat(controller.proposalCards(null, null, null, session, polled, new MockHttpServletResponse()))
                .isEqualTo("training/plan-proposal-wait :: polled");
        assertThat(polled.getAttribute("readyTo")).as("nessun taccuino di scheda").isEqualTo(0);

        runTheJobs();
        verify(gymBuilder, never()).draftForAPlan(any(), anyInt(), any(), any());
        assertThat(page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap());
        assertThat(written().review()).isEqualTo(COACHS);
        verify(gymBuilder, never()).saveForAPlan(any(), any());
    }

    @Test
    @DisplayName("se il coach non legge, un piano senza schede si vede subito, com'era")
    void withoutACoachThereIsNothingToWaitFor() {
        when(reviewer.reads(any())).thenReturn(false);
        send("RUNNING");
        assertThat(queued).isEmpty();
        assertThat(page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap());
        assertThat(written().review()).isEqualTo(PlanReview.NONE);
    }

    @Test
    @DisplayName("«Mettile lo stesso» tiene il piano del coach senza rileggerlo, «Rifai solo le schede» lo rilegge")
    void whatIsReadAgain() {
        send("STRENGTH");
        runTheJobs();
        page(new ExtendedModelMap());

        assertThat(controller.beside("true", session, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/proposta");
        assertThat(page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        assertThat(queued).as("i giorni del coach restano").isEmpty();

        when(gymBuilder.revise(eq(ATHLETE), any(), eq(corrected.cards()), eq("più petto"))).thenReturn(written);
        controller.redoCards("più petto", session);
        assertThat(queued).hasSize(1);
        assertThat(page(new ExtendedModelMap())).isEqualTo("training/plan-proposal-wait");
        runTheJobs();
        assertThat(page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        verify(reviewer, times(2)).review(eq(ATHLETE), any(), eq(written), any());
        controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap());
        assertThat(written().review()).isEqualTo(COACHS);
    }
}
