package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanReview;
import app.myono.dto.PlanReview.Slot;
import app.myono.dto.PlanWishes.HardRun;
import app.myono.model.SportType;
import app.myono.service.GymProgress;
import app.myono.service.PlanBookService;
import app.myono.service.PlanReviewer;
import app.myono.dto.PlanReview.Role;

/**
 * The coach reads the whole plan before the athlete sees it (28/12, «faglielo leggere al modello»): the proposal waits for it
 * with cards or without, shows the plan as the coach left it, and the yes writes exactly that one.
 */
class TheCoachReadsThePlanBeforeTheProposalTest {

    private static final PlanReview COACHS = new PlanReview(Map.of(DayOfWeek.SUNDAY, new Slot(SportType.RUNNING, Role.LONG)),
            List.of(HardRun.HILLS));

    private final NewPlanForTests plan = new NewPlanForTests();
    private final GymDraft written = GymDraft.of(List.of(new GymCard("Gambe A", null, "per la corsa", List.of())));
    private final GymDraft corrected = GymDraft.of(List.of(new GymCard("Gambe A", null, null, List.of())));

    TheCoachReadsThePlanBeforeTheProposalTest() {
        plan.writesCards(written);
        when(plan.reviewer.reads(any())).thenReturn(true);
        when(plan.reviewer.review(any(), any(), any(), any())).thenReturn(new PlanReviewer.Prepared(corrected, COACHS));
        when(plan.reviewer.review(any(), any(), isNull(), any())).thenReturn(new PlanReviewer.Prepared(null, COACHS));
    }

    /** A plan of runs alone, with no gym card to write. */
    private void runsOnly() {
        plan.trains(SportType.RUNNING);
        plan.asked();
    }

    @Test
    @DisplayName("con le schede di Myono: la proposta mostra quelle corrette, e il sì scrive il piano del coach")
    void theCardsAndTheWeeksOfTheCoach() {
        plan.asked();
        assertThat(plan.queued).hasSize(1);
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal-wait");
        verify(plan.reviewer, never()).review(any(), any(), any(), any());

        plan.runTheJobs();
        verify(plan.reviewer).review(eq(NewPlanForTests.ATHLETE), any(), eq(written), any());
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        ArgumentCaptor<PlanBookService.Request> proposed = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(plan.proposals, atLeastOnce()).propose(eq(NewPlanForTests.ATHLETE), proposed.capture(), eq(corrected), any());
        assertThat(proposed.getValue().review()).as("le settimane della proposta sono quelle del coach").isEqualTo(COACHS);
        plan.page(new ExtendedModelMap());
        assertThat(plan.queued).as("riaperta, non si rilegge").isEmpty();

        assertThat(plan.yes()).isEqualTo("redirect:/dashboard");
        assertThat(plan.written().review()).isEqualTo(COACHS);
        verify(plan.proposals).writeCards(eq(NewPlanForTests.ATHLETE), eq(NewPlanForTests.PLAN), any(), eq(corrected));
        verify(plan.reviewer, times(1)).review(any(), any(), any(), any());
    }

    @Test
    @DisplayName("senza schede da scrivere la proposta aspetta lo stesso il coach, e l'attesa non parla di schede")
    void aPlanWithNoCardsWaitsForTheCoachToo() {
        runsOnly();
        assertThat(plan.queued).as("un lavoro anche senza schede").hasSize(1);
        ExtendedModelMap waiting = new ExtendedModelMap();
        assertThat(plan.page(waiting)).isEqualTo("training/plan-proposal-wait");
        assertThat(((GymProgress.Shown) waiting.getAttribute("draftProgress")).step())
                .as("«Scrivo la scheda 1» c'è solo mentre si scrive").isNotEqualTo(GymProgress.Step.WRITE);
        ExtendedModelMap polled = new ExtendedModelMap();
        assertThat(plan.proposal.cards(null, null, null, plan.session, polled, new MockHttpServletResponse()))
                .isEqualTo("training/plan-proposal-wait :: polled");
        assertThat(polled.getAttribute("readyTo")).as("nessun taccuino di scheda").isEqualTo(0);

        plan.runTheJobs();
        verify(plan.gymBuilder, never()).draftForAPlan(any(), anyInt(), any(), any());
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        plan.yes();
        assertThat(plan.written().review()).isEqualTo(COACHS);
        verify(plan.proposals, never()).writeCards(any(), any(), any(), any());
    }

    @Test
    @DisplayName("se il coach non legge, un piano senza schede si vede subito, com'era")
    void withoutACoachThereIsNothingToWaitFor() {
        when(plan.reviewer.reads(any())).thenReturn(false);
        runsOnly();
        assertThat(plan.queued).isEmpty();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        plan.yes();
        assertThat(plan.written().review()).isEqualTo(PlanReview.NONE);
    }

    @Test
    @DisplayName("«Mettile lo stesso» tiene il piano del coach senza rileggerlo")
    void theDaysWithOthersDoNotCallItAgain() {
        plan.asked();
        plan.runTheJobs();
        plan.page(new ExtendedModelMap());

        assertThat(plan.proposal.beside("true", plan.session, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/proposta");
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        assertThat(plan.queued).as("i giorni del coach restano").isEmpty();
        plan.yes();
        assertThat(plan.written().review()).isEqualTo(COACHS);
        verify(plan.reviewer, times(1)).review(any(), any(), any(), any());
    }
}
