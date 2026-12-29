package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanCard;
import app.myono.dto.ProposedWeek;
import app.myono.exception.NotFoundException;
import app.myono.model.BesideChoice;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.service.AthleteEventService;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCalendar;
import app.myono.service.PlanOutcomes;
import app.myono.service.PlanProposals;
import app.myono.service.PlannedSessionService;

/**
 * Il piano si propone prima di scriversi (06/11, Davide: <i>«in questa fase lui ha già creato e inserito il piano, no, nella
 * schermata prima crea il piano diventa "visiona proposta del piano" e in questa diventa effettivamente "conferma e metti a
 * calendario"»</i>): le due domande portano alla proposta e non creano niente; il sì crea, una volta, con la richiesta della
 * proposta; la proposta di un altro atleta non vale.
 */
class ThePlanIsProposedBeforeItIsWrittenTest {

    private final NewPlanForTests plan = new NewPlanForTests();

    private PendingPlans.Pending waiting() {
        return (PendingPlans.Pending) plan.session.getAttribute(PendingPlans.PENDING);
    }

    @Test
    @DisplayName("«Scrivi il mio piano»: alla proposta, e niente di creato")
    void theQuestionsLeadToTheProposal() {
        plan.because("FIT");
        assertThat(plan.on("MONDAY", "WEDNESDAY", "FRIDAY")).isEqualTo("redirect:/piani/proposta");
        verify(plan.book, never()).create(any(), any());
        assertThat(waiting()).isNotNull();
    }

    @Test
    @DisplayName("«Va bene, si parte»: il piano si crea, una volta, e si torna a Oggi; le risposte e la proposta se ne vanno")
    void theConfirmationWritesIt() {
        plan.asked();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(plan.proposal.confirm(plan.session, redirect)).isEqualTo("redirect:/dashboard");
        assertThat(NewPlanForTests.flash(redirect)).containsEntry("successKey", "plan.started");
        verify(plan.book).create(any(), any());
        verify(plan.welcome).done(NewPlanForTests.ATHLETE);
        assertThat(waiting()).isNull();
        assertThat(plan.session.getAttribute(NewPlanController.ANSWERS)).as("il prossimo piano comincia da capo").isNull();
        assertThat(plan.yes()).as("una seconda conferma non crea un altro piano").isEqualTo("redirect:/piani/nuovo");
    }

    /**
     * «Indietro» from the proposal is the page of the days, with the days (01/12, Luca: *«"no cambia qualcosa" deve riportarmi
     * indietro»*; 12/12: *«se torno indietro devo sempre essere mandato allo step precedente non all'inizio»*).
     */
    @Test
    @DisplayName("Indietro dalla proposta: la pagina dei giorni, con i giorni di prima, e niente si scrive")
    void backIsThePageOfTheDays() {
        plan.asked();
        plan.runTheJobs();
        ExtendedModelMap shown = new ExtendedModelMap();
        assertThat(plan.page(shown)).isEqualTo("training/plan-proposal");
        assertThat(shown).containsEntry("backTo", "/piani/nuovo/giorni").containsEntry("backExact", true);

        ExtendedModelMap days = new ExtendedModelMap();
        assertThat(plan.questions.days(Locale.ITALIAN, plan.session, days, new RedirectAttributesModelMap()))
                .isEqualTo("training/plan-days");
        assertThat(days.get("chosenDays")).isEqualTo(List.of("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY"));
        verify(plan.book, never()).create(any(), any());
    }

    @Test
    @DisplayName("la proposta nomina la gara del suo piano: quella del calendario toccata, o quella nuova che si segna; un piano senza gara nessuna")
    void theRaceIsOnItsPlan() {
        AthleteEventView test = date(EventKind.TEST, "Test 5 km", 100);
        AthleteEventView half = date(EventKind.RACE, "Mezza di Firenze", 90);
        AthleteEventView later = date(EventKind.RACE, "Maratona di Roma", 95);
        when(plan.events.view(any(), eq(half.id()), any())).thenReturn(Optional.of(half));
        plan.because("RACE");
        plan.questions.towards(half.id().toString(), null, null, null, null, plan.session, new RedirectAttributesModelMap());
        assertThat(raceShown(List.of(later, half, test))).as("la sua, non l'ultima").isEqualTo(half);
        plan.questions.towards(null, "MARATHON", null, "3", null, plan.session, new RedirectAttributesModelMap());
        assertThat(raceShown(List.of(half, test))).as("una gara, non il test").isEqualTo(half);
        plan.because("FIT");
        assertThat(raceShown(List.of(half))).isNull();
    }

    private static AthleteEventView date(EventKind kind, String title, int daysAway) {
        return new AthleteEventView(UUID.randomUUID(), NewPlanForTests.TODAY.plusDays(daysAway), kind, title, null, SportType.RUNNING, daysAway,
                null, null, null, false);
    }

    /** The race the proposal shows for a plan with these dates. */
    private Object raceShown(List<AthleteEventView> dates) {
        PlanCard card = new PlanCard(NewPlanForTests.PLAN, "Piano", List.of("race"), null, null, "28 dic", "28 mar",
                true, true, false, false, 1, 12, dates);
        when(plan.proposals.propose(any(), any(), any(), any())).thenReturn(new PlanProposals.Proposal(
                new PlanBookService.Outcome(NewPlanForTests.PLAN, null, null, 16, 0, 0), card, ProposedWeek.NONE, List.of(), null, null));
        plan.on("MONDAY", "WEDNESDAY", "SUNDAY");
        plan.runTheJobs();
        ExtendedModelMap shown = new ExtendedModelMap();
        assertThat(plan.page(shown)).isEqualTo("training/plan-proposal");
        return shown.get("planRace");
    }

    /**
     * «Mettile lo stesso», «Saltale» e «Non metterle» (30/11): la stessa richiesta con le sedute anche nei giorni occupati, o
     * no, e la proposta si rifà; niente si scrive. Una parola che non è una delle tre scelte è un 404, e senza proposta in
     * attesa si torna alla prima domanda.
     */
    @Test
    @DisplayName("«Mettile lo stesso» rifà la proposta con le sedute accanto, «Saltale» senza; niente si scrive")
    void besideIsAChoiceOnTheProposal() {
        assertThat(beside("true")).as("senza proposta, alla prima domanda").isEqualTo("redirect:/piani/nuovo");
        plan.asked();
        assertThat(beside("true")).isEqualTo("redirect:/piani/proposta");
        assertThat(waiting().request().besideOthers()).isTrue();
        assertThat(waiting().request().hardBesideOk()).as("con il sì, le dure insieme si chiedono").isTrue();
        assertThat(beside("senza-dure")).isEqualTo("redirect:/piani/proposta");
        assertThat(waiting().request().besideOthers()).as("«Non metterle»: accanto lo stesso").isTrue();
        assertThat(waiting().request().hardBesideOk()).as("ma senza due dure insieme").isFalse();
        assertThat(beside("false")).isEqualTo("redirect:/piani/proposta");
        assertThat(waiting().request().besideOthers()).isFalse();
        assertThatThrownBy(() -> beside("forse")).isInstanceOf(NotFoundException.class);
        verify(plan.book, never()).create(any(), any());
    }

    private String beside(String yes) {
        return plan.proposal.beside(yes, plan.session, new RedirectAttributesModelMap());
    }

    /**
     * L'interruttore della pagina del piano (30/11, Luca: cambiare idea dopo, senza rifare il piano): la scelta va al servizio,
     * che la mette sul piano e lo riscrive, e la pagina dice com'è andata; un piano che non è uno di quelli dice che non c'è
     * più, e una parola che non è una scelta è un 404.
     */
    @Test
    @DisplayName("l'interruttore della pagina del piano: la scelta, le settimane riscritte, e le righe di com'è andata")
    void theSwitchOnThePlanRewritesIt() {
        UUID athlete = NewPlanForTests.ATHLETE;
        UUID open = NewPlanForTests.PLAN;
        PlanBookController page = new PlanBookController(plan.book, plan.programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class), mock(PlanOutcomes.class), plan.currentUser);
        var alongside = new PlanCalendar.Alongside(5, List.of(), List.of(LocalDate.of(2026, 11, 30)));
        when(plan.book.beside(athlete, open, BesideChoice.WITHOUT_HARD))
                .thenReturn(Optional.of(new PlanCalendar.Written(14, 1, 0, alongside)));
        var flash = new RedirectAttributesModelMap();
        assertThat(page.besideOnThePlan(open, "senza-dure", Locale.ITALIAN, flash)).isEqualTo("redirect:/piani/" + open);
        Map<String, Object> said = new HashMap<>(flash.getFlashAttributes());
        assertThat(said).containsEntry("writtenCount", 14).containsEntry("droppedCount", 1).containsEntry("besideSaved", true);
        var beside = (PlanProposals.Beside) flash.getFlashAttributes().get("beside");
        assertThat(beside.sessions()).isEqualTo(5);
        assertThat(beside.hardSkipped()).containsExactly("lun 30 nov");

        when(plan.book.beside(athlete, open, BesideChoice.OFF)).thenReturn(Optional.empty());
        var gone = new RedirectAttributesModelMap();
        page.besideOnThePlan(open, "false", Locale.ITALIAN, gone);
        assertThat(NewPlanForTests.flash(gone)).containsEntry("planError", "trainingPlan.error.gone").doesNotContainKey("writtenCount");
        assertThatThrownBy(() -> page.besideOnThePlan(open, "forse", Locale.ITALIAN, new RedirectAttributesModelMap()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("la proposta di un altro atleta, nella stessa sessione, non si conferma")
    void anotherAthletesProposalIsNotConfirmed() {
        plan.asked();
        plan.signedIn(UUID.randomUUID());
        assertThat(plan.yes()).isEqualTo("redirect:/piani/nuovo");
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("redirect:/piani/nuovo");
        verify(plan.book, never()).create(any(), any());
    }

    /** Between the proposal and the yes the calendar can change: the refusal goes back to its own question. */
    @Test
    @DisplayName("un piano che non si può più creare torna alla domanda del suo rifiuto, e non resta in attesa")
    void aPlanThatCanNoLongerBeCreatedGoesBack() {
        plan.asked();
        plan.runTheJobs();
        plan.answers(new PlanBookService.Outcome(null, "trainingPlan.error.tooMany", null));
        assertThat(plan.yes()).isEqualTo("redirect:/piani/nuovo/giorni");
        assertThat(waiting()).isNull();

        plan.answers(new PlanBookService.Outcome(NewPlanForTests.PLAN, null, null, 16, 0, 0));
        plan.asked();
        plan.answers(new PlanBookService.Outcome(null, "trainingPlan.error.tooMany", null));
        assertThat(plan.page(new ExtendedModelMap())).isEqualTo("redirect:/piani/nuovo/giorni");
        assertThat(waiting()).isNull();
    }
}
