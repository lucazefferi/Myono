package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.DisciplineMix;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanNoteSaid;
import app.myono.dto.PlanWishes;
import app.myono.model.SportType;
import app.myono.service.PlanBookService;
import app.myono.service.PlanNoteReader;

/**
 * «Cambia qualcosa: scrivilo o dillo», under the week (28/12). It was the box of «Nuovo piano» (05/11, Luca: <i>«la creazione del
 * piano le tiene in considerazione»</i>), and the only way to change something was to go back to the form (18/12: <i>«se clicco
 * "cambia qualcosa" torna all'inizio ma io volevo solo rifare le schede»</i>): now the words change the week in view, and what
 * was asked before stays.
 */
class TheAthletesWordsChangeThePlanTest {

    private final NewPlanForTests plan = new NewPlanForTests();
    private final GymDraft cards = GymDraft.of(List.of(new GymCard("Parte alta", null, null, List.of()),
            new GymCard("Gambe", null, null, List.of())));

    TheAthletesWordsChangeThePlanTest() {
        plan.writesCards(cards);
        plan.asked();
        plan.runTheJobs();
        plan.page(new ExtendedModelMap());
    }

    private void reads(PlanWishes wishes, PlanChange change, boolean left) {
        when(plan.reader.read(eq(NewPlanForTests.ATHLETE), any(), any())).thenReturn(new PlanNoteReader.Read(wishes, change, left, null));
    }

    private Map<String, Object> say(String words) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        plan.proposal.change(words, plan.session, redirect);
        return NewPlanForTests.flash(redirect);
    }

    private static PlanWishes off(DayOfWeek day) {
        return new PlanWishes(Set.of(day), Map.of(), Set.of());
    }

    @Test
    @DisplayName("«mercoledì no, la domenica sempre corsa»: letto con il piano davanti, la settimana si rifà, e la proposta dice cosa ha preso")
    void theWordsChangeTheWeek() {
        reads(new PlanWishes(Set.of(DayOfWeek.WEDNESDAY), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of()),
                new PlanChange(Set.of(DayOfWeek.SUNDAY), null, null, null, null, null, false), false);
        assertThat(say("  il mercoledì non posso, la domenica sempre corsa ")).isEmpty();

        ArgumentCaptor<PlanNoteReader.Now> now = ArgumentCaptor.forClass(PlanNoteReader.Now.class);
        verify(plan.reader).read(eq(NewPlanForTests.ATHLETE), now.capture(), eq("il mercoledì non posso, la domenica sempre corsa"));
        assertThat(now.getValue().sports()).containsExactly(SportType.RUNNING, SportType.STRENGTH);
        assertThat(now.getValue().week()).as("«una corsa in meno» si conta da qui")
                .containsExactly(new DisciplineMix.Part(SportType.RUNNING, 2), new DisciplineMix.Part(SportType.STRENGTH, 2));
        assertThat(now.getValue().days()).containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);
        assertThat(now.getValue().weeks()).isEqualTo(12);

        assertThat(plan.request().daysOff()).containsExactlyInAnyOrder(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
                DayOfWeek.SATURDAY);
        assertThat(plan.request().daysPerWeek()).isEqualTo((short) 3);
        assertThat(plan.request().wishes().sports()).containsEntry(DayOfWeek.SUNDAY, SportType.RUNNING);

        plan.runTheJobs();
        ExtendedModelMap shown = new ExtendedModelMap();
        plan.page(shown);
        assertThat(shown.getAttribute("understood")).asList().extracting("key").containsExactly("trainingPlan.note.rule.on",
                "trainingPlan.note.rule.off", "trainingPlan.note.rule.sport");
        verify(plan.book, never()).create(any(), any());
    }

    /** The second change does not undo the first: the last word wins only where they disagree. */
    @Test
    @DisplayName("una seconda richiesta si aggiunge alla prima, e tornando ai giorni quelli toccati lì sono quelli che valgono")
    void aSecondChangeJoinsTheFirst() {
        reads(off(DayOfWeek.WEDNESDAY), PlanChange.NONE, false);
        say("mercoledì no");
        reads(PlanWishes.NONE, new PlanChange(null, null, null, 45, null, null, false), false);
        say("sedute più corte");
        assertThat(plan.request().daysOff()).contains(DayOfWeek.WEDNESDAY);
        assertThat(plan.request().gym().asked().minutes()).isEqualTo(45);

        ExtendedModelMap days = new ExtendedModelMap();
        plan.questions.days(java.util.Locale.ITALIAN, plan.session, days, new RedirectAttributesModelMap());
        assertThat(days.get("chosenDays")).as("«Indietro» trova i giorni del piano che si vede")
                .isEqualTo(List.of("MONDAY", "FRIDAY", "SUNDAY"));
        plan.on("MONDAY", "WEDNESDAY");
        assertThat(plan.request().daysOff()).as("toccato di nuovo, il mercoledì c'è").doesNotContain(DayOfWeek.WEDNESDAY);
        assertThat(plan.request().gym().asked().minutes()).as("le altre richieste restano").isEqualTo(45);
    }

    /** Luca, 18/12: «io volevo solo rifare le schede»: the ones in view are corrected, not designed again from nothing. */
    @Test
    @DisplayName("parole sulla palestra correggono le schede che si vedono; se la settimana ne vuole di più o di meno, si riscrivono")
    void theCardsInViewAreCorrected() {
        GymDraft again = GymDraft.of(List.of(new GymCard("Parte alta", null, null, List.of()), new GymCard("Stacco", null, null, List.of())));
        when(plan.gymBuilder.revise(eq(NewPlanForTests.ATHLETE), any(), eq(cards.cards()), eq("metti lo stacco"))).thenReturn(again);
        clearInvocations(plan.gymBuilder);
        reads(PlanWishes.NONE, new PlanChange(null, null, null, null, null, null, true), false);
        say("metti lo stacco");
        assertThat(plan.queued).as("un lavoro solo").hasSize(1);
        assertThat(plan.page(new ExtendedModelMap())).as("la proposta lo aspetta").isEqualTo("training/plan-proposal-wait");
        plan.runTheJobs();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        verify(plan.proposals).propose(any(), any(), eq(again), any());
        verify(plan.gymBuilder, never()).draftForAPlan(any(), anyInt(), any(), any());

        reads(PlanWishes.NONE, new PlanChange(null, null, Map.of(SportType.STRENGTH, 3), null, null, null, true), false);
        say("tre palestre, con più petto");
        plan.runTheJobs();
        verify(plan.gymBuilder).draftForAPlan(eq(NewPlanForTests.ATHLETE), eq(3), any(), any());
    }

    @Test
    @DisplayName("parole che non parlano della palestra non riscrivono le schede, se restano quelle")
    void theCardsStayWhenTheyAreTheSame() {
        clearInvocations(plan.gymBuilder);
        reads(new PlanWishes(Set.of(), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of()), PlanChange.NONE, false);
        say("la domenica corro");
        plan.runTheJobs();
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("training/plan-proposal");
        verify(plan.gymBuilder, never()).draftForAPlan(any(), anyInt(), any(), any());
        verify(plan.gymBuilder, never()).revise(any(), any(), any(), any());
        verify(plan.proposals, org.mockito.Mockito.atLeast(2)).propose(any(), any(), eq(cards), any());
    }

    /** 16/12, Luca, with «alterna soglia e ripetute» dropped without a word: what is not understood is said. */
    @Test
    @DisplayName("quello che non si capisce si dice, con le parole ancora lì: non letto, non capito, una parte lasciata, o un piano impossibile")
    void nothingIsDroppedInSilence() {
        when(plan.reader.read(any(), any(), any())).thenReturn(new PlanNoteReader.Read(PlanWishes.NONE, PlanChange.NONE, false,
                "trainingPlan.note.unread"));
        assertThat(say("domenica corsa")).containsEntry("changeError", "trainingPlan.note.unread").containsEntry("changeWords", "domenica corsa");
        reads(PlanWishes.NONE, PlanChange.NONE, true);
        assertThat(say("corse più lunghe")).containsEntry("changeError", "plan.change.notUnderstood");
        reads(new PlanWishes(Set.of(DayOfWeek.values()), Map.of(), Set.of()), PlanChange.NONE, false);
        assertThat(say("non posso mai")).containsEntry("changeError", "trainingPlan.error.noDays");
        reads(off(DayOfWeek.MONDAY), PlanChange.NONE, false);
        plan.answers(new PlanBookService.Outcome(null, "trainingPlan.error.mix", null));
        assertThat(say("lunedì no")).containsEntry("changeError", "trainingPlan.error.mix");

        plan.answers(new PlanBookService.Outcome(NewPlanForTests.PLAN, null, null, 16, 0, 0));
        ExtendedModelMap same = new ExtendedModelMap();
        plan.page(same);
        assertThat(same.getAttribute("understood")).as("la settimana è rimasta quella").isEqualTo(List.<PlanNoteSaid>of());

        reads(off(DayOfWeek.MONDAY), PlanChange.NONE, true);
        say("lunedì no, e corse più lunghe");
        plan.runTheJobs();
        ExtendedModelMap left = new ExtendedModelMap();
        plan.page(left);
        assertThat(left.getAttribute("changeLeft")).as("detto dopo l'attesa, dove un flash non arriva").isEqualTo(true);
    }

    @Test
    @DisplayName("senza parole niente lettura, e senza una proposta si torna alla prima domanda")
    void noWordsNoCall() {
        assertThat(say("   ")).isEmpty();
        verify(plan.reader, never()).read(any(), any(), any());
        NewPlanForTests nobody = new NewPlanForTests();
        assertThat(nobody.proposal.change("lunedì no", nobody.session, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/nuovo");
    }
}
