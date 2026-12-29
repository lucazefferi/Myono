package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.service.GymProgress;
import app.myono.service.GymProgress.Shown;
import app.myono.service.GymProgress.Step;
import app.myono.service.PlanBookService;

/**
 * Myono's gym cards are in the proposal of the plan (16/12, Luca: <i>«Le schede che devono essere subito alla proposta,
 * animazione di creazione piano»</i>; until then they were written only at the yes, and the proposal said so in a sentence):
 * while they are written the proposal is the waiting screen, then it shows them, and the yes saves the ones shown.
 */
class TheProposalShowsItsCardsTest {

    private final NewPlanForTests plan = new NewPlanForTests();
    private final GymDraft cards = GymDraft.of(List.of(new GymCard("Gambe A", java.time.DayOfWeek.MONDAY, null, List.of())));

    TheProposalShowsItsCardsTest() {
        plan.writesCards(cards);
    }

    private String polled(String last, ExtendedModelMap model, MockHttpServletResponse response) {
        return plan.proposal.cards(last, null, null, plan.session, model, response);
    }

    @Test
    @DisplayName("while Myono writes the cards the proposal waits with the plan's screen, then shows them")
    void theProposalWaitsForTheCardsThenShowsThem() {
        plan.asked();
        assertThat(plan.queued).as("the cards start with «Scrivi il mio piano»").hasSize(1);

        var waiting = new ExtendedModelMap();
        assertThat(plan.page(waiting)).isEqualTo("training/plan-proposal-wait");
        assertThat(waiting.getAttribute("planWait")).isEqualTo(true);
        assertThat(waiting.getAttribute("planCardNow")).as("«Scrivo la scheda 1»").isEqualTo(1);
        assertThat(waiting.getAttribute("otherReady")).as("the two runs of the week are written at once").asInstanceOf(LIST).hasSize(2);
        assertThat(waiting.getAttribute("readyOffset")).as("the gym cards count after them").isEqualTo(2);
        var writing = new ExtendedModelMap();
        assertThat(polled(null, writing, new MockHttpServletResponse())).isEqualTo("training/plan-proposal-wait :: polled");
        assertThat(writing.getAttribute("planFinal")).isNull();

        plan.runTheJobs();
        var last = new ExtendedModelMap();
        assertThat(polled(null, last, new MockHttpServletResponse()))
                .as("the cards are there: «Scrivo il piano di allenamento» before the proposal")
                .isEqualTo("training/plan-proposal-wait :: polled");
        assertThat(last.getAttribute("planFinal")).isEqualTo(true);
        // Luca, 18/12: «quando una scheda è pronta fai apparire un mini taccuino [...] "scheda 1 pronta" [...] e alla fine
        // "piano pronto"». The poll says how many notebooks the page already has; the answer adds only the new ones.
        assertThat(writing.getAttribute("readyFrom")).isEqualTo(1);
        assertThat(writing.getAttribute("readyTo")).as("nothing ready while it is written").isEqualTo(0);
        assertThat(last.getAttribute("readyFrom")).isEqualTo(1);
        assertThat(last.getAttribute("readyTo")).as("the two gym cards of the plan are ready").isEqualTo(2);
        var reload = new MockHttpServletResponse();
        assertThat(polled("", new ExtendedModelMap(), reload)).isNull();
        assertThat(reload.getHeader("HX-Refresh")).isEqualTo("true");

        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        verify(plan.proposals).propose(eq(NewPlanForTests.ATHLETE), any(), eq(cards), eq(Locale.ITALIAN));
        verify(plan.proposals, times(2).description("one plan per page: the wait's and this one")).propose(any(), any(), any(), any());
        assertThat(plan.queued).as("opened again, the proposal does not pay for the cards twice").isEmpty();
        plan.page(new ExtendedModelMap());
        assertThat(plan.queued).isEmpty();
        verify(plan.gymBuilder, times(1)).draftForAPlan(eq(NewPlanForTests.ATHLETE), anyInt(), any(), any());
    }

    /** 28/12: «Indietro», another day and «Scrivi il mio piano» again wrote two cards a second time, a minute and a paid call. */
    @Test
    @DisplayName("going back for another day keeps the cards, whether they had been shown or were still being written")
    void anotherDayDoesNotWriteTheCardsAgain() {
        plan.asked();
        plan.on("MONDAY", "WEDNESDAY", "FRIDAY", "SATURDAY");
        assertThat(plan.queued).as("one job at a time").hasSize(1);
        plan.runTheJobs();
        assertThat(plan.page(new ExtendedModelMap())).as("the plan changed while they were written: read again").isEqualTo(
                "training/plan-proposal-wait");
        plan.runTheJobs();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");

        plan.on("MONDAY", "TUESDAY", "THURSDAY", "SATURDAY");
        plan.runTheJobs();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        verify(plan.gymBuilder, times(1)).draftForAPlan(eq(NewPlanForTests.ATHLETE), anyInt(), any(), any());
        plan.on("MONDAY", "SATURDAY");
        plan.runTheJobs();
        verify(plan.gymBuilder, times(2).description("one gym instead of two: another card")).draftForAPlan(any(), anyInt(), any(), any());
    }

    /** The cards are a job only once the plan can be created: a proposal that is refused pays the coach for nothing (23/12). */
    @Test
    @DisplayName("a plan that is refused does not start the cards")
    void aRefusedPlanStartsNoCards() {
        plan.answers(new PlanBookService.Outcome(null, "trainingPlan.error.cards", null, 0, 0, 0));
        plan.asked();
        assertThat(plan.queued).as("no job for a plan that is not there").isEmpty();
        assertThat(plan.page(new ExtendedModelMap())).startsWith("redirect:");
        assertThat(plan.queued).isEmpty();
    }

    @Test
    @DisplayName("the yes saves the cards the proposal showed, and does not ask the model again")
    void theYesSavesTheCardsShown() {
        plan.asked();
        plan.runTheJobs();
        plan.page(new ExtendedModelMap());

        assertThat(plan.yes()).isEqualTo("redirect:/dashboard");
        verify(plan.proposals).writeCards(eq(NewPlanForTests.ATHLETE), eq(NewPlanForTests.PLAN), any(), eq(cards));
        verify(plan.gymBuilder, never()).writeForAPlan(any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("the notebooks: a card is ready when its parts are; all of them when the job is done")
    void theCardsReady() {
        assertThat(PlanProposalController.cardsReady(new Shown(Step.WRITE, 40, 0, 3), 3, false)).isZero();
        assertThat(PlanProposalController.cardsReady(new Shown(Step.WRITE, 60, 2, 3), 3, false)).isEqualTo(2);
        assertThat(PlanProposalController.cardsReady(new Shown(Step.WRITE, 50, 1, 2), 1, false))
                .as("one card in two halves: not ready with one half").isZero();
        assertThat(PlanProposalController.cardsReady(new Shown(Step.WRITE, 90, 1, 2), 3, true)).as("done: every card").isEqualTo(3);
    }

    @Test
    @DisplayName("«Scrivo la scheda N»: the parts written together count towards the cards, never past the last")
    void theScreenSaysWhichCard() {
        assertThat(PlanProposalController.cardNow(new Shown(Step.WRITE, 40, 0, 3), 3)).isEqualTo(1);
        assertThat(PlanProposalController.cardNow(new GymProgress.Shown(Step.WRITE, 60, 2, 3), 3)).isEqualTo(3);
        assertThat(PlanProposalController.cardNow(new GymProgress.Shown(Step.WRITE, 90, 3, 3), 3)).isEqualTo(3);
        assertThat(PlanProposalController.cardNow(new GymProgress.Shown(Step.WRITE, 50, 1, 2), 1))
                .as("one card in two halves").isEqualTo(1);
    }
}
