package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanProposals;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

/**
 * Il piano si propone prima di scriversi (06/11, Davide: <i>«in questa fase lui ha già creato e inserito il piano, no, nella
 * schermata prima crea il piano diventa "visiona proposta del piano" e in questa diventa effettivamente "conferma e metti a
 * calendario"»</i>): il modulo porta alla proposta e non crea niente; la conferma crea, una volta, con la richiesta della
 * proposta; la proposta di un altro atleta non vale.
 */
class ThePlanIsProposedBeforeItIsWrittenTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final PlanBookService book = mock(PlanBookService.class);
    private final PlanProposals proposals = mock(PlanProposals.class);
    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final MockHttpSession session = new MockHttpSession();
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PlanBookController controller;

    ThePlanIsProposedBeforeItIsWrittenTest() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new app.myono.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"),
                java.time.LocalDate.of(2026, 12, 1), java.time.LocalTime.NOON));
        controller = new PlanBookController(book, programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class, org.mockito.Mockito.RETURNS_DEEP_STUBS), currentUser, athlete,
                new RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.myono.service.WeekAvailabilityService.class), null, proposals);
        PlanBookService.Outcome created = new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0);
        when(proposals.propose(any(), any(), any())).thenReturn(new PlanProposals.Proposal(created, null, List.of()));
        when(proposals.outcomeOf(any(), any())).thenReturn(created);
        when(book.create(any(), any())).thenReturn(created);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    private String send() {
        return controller.save("IMPROVE_SPORT", "Forza", "STRENGTH", null, "settimane", "8", null, null, null, null, null,
                null, (short) 3, null, null, null, null, null, null, "nuove", null, null, null, null, Map.of(),
                Locale.ITALIAN, new RedirectAttributesModelMap());
    }

    @Test
    @DisplayName("«Visiona proposta del piano»: alla proposta, e niente di creato")
    void theFormLeadsToTheProposal() {
        assertThat(send()).isEqualTo("redirect:/piani/proposta");
        verify(book, never()).create(any(), any());
        assertThat(session.getAttribute(PlanBookController.PENDING)).isNotNull();
    }

    @Test
    @DisplayName("«Conferma e metti a calendario»: il piano si crea, una volta, e la proposta se ne va")
    void theConfirmationWritesIt() {
        send();
        assertThat(controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap()))
                .startsWith("redirect:/piani/" + PLAN);
        verify(book).create(any(), any());
        assertThat(session.getAttribute(PlanBookController.PENDING)).isNull();
        assertThat(controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap()))
                .as("una seconda conferma non crea un altro piano").isEqualTo("redirect:/piani/nuovo");
    }

    /**
     * «No, cambio qualcosa» riporta al modulo (01/12, Luca, con la proposta sul telefono: *«"no cambia qualcosa" deve
     * riportarmi indietro non aprire la input sotto»*). Fino ad allora apriva un riquadro per scrivere le modifiche, che
     * rifaceva la proposta dalle parole. Ora il modulo torna com'era scritto, sull'ultimo passo - il riepilogo e il riquadro
     * delle parole -, e la proposta resta finché non se ne chiede un'altra. Niente si scrive.
     */
    @Test
    @DisplayName("«No, cambio qualcosa»: il modulo com'era scritto, sull'ultimo passo; la freccia dal primo; niente si scrive")
    void noTakesYouBackToTheForm() {
        send();
        var model = new org.springframework.ui.ExtendedModelMap();

        assertThat(controller.resume("", session, Locale.ITALIAN, model)).isEqualTo("training/plan-new");
        assertThat(model.getAttribute("draft")).as("le risposte di prima")
                .isEqualTo(((PlanBookController.PendingPlan) session.getAttribute(PlanBookController.PENDING)).draft());
        assertThat(model.getAttribute("planStep")).as("sull'ultimo passo, con il riepilogo e le parole")
                .isEqualTo(PlanBookController.LAST_STEP);

        var arrow = new org.springframework.ui.ExtendedModelMap();
        controller.resume(null, session, Locale.ITALIAN, arrow);
        assertThat(arrow.getAttribute("planStep")).as("la freccia in cima riapre dal primo, come prima").isNull();
        verify(book, never()).create(any(), any());
    }

    /**
     * La scelta sui giorni con altri allenamenti sopravvive al ritorno al modulo (revisione dell'01/12): «Mettile lo stesso»,
     * poi «No, cambio qualcosa» e il modulo rimandato - la proposta rifatta la teneva quando le parole si scrivevano sotto la
     * proposta, e senza il campo nascosto tornava a saltare quei giorni senza dirlo.
     */
    @Test
    @DisplayName("«Mettile lo stesso», poi «No, cambio qualcosa»: il modulo la riporta, e la proposta rifatta la tiene")
    void theBesideChoiceSurvivesGoingBack() {
        send();
        controller.beside("true", session, new RedirectAttributesModelMap());
        var model = new org.springframework.ui.ExtendedModelMap();
        controller.resume("", session, Locale.ITALIAN, model);
        assertThat(model.getAttribute("besideKept")).isEqualTo("true");

        controller.save("IMPROVE_SPORT", "Forza", "STRENGTH", null, "settimane", "8", null, null, null, null, null,
                null, (short) 3, null, null, null, null, null, null, "nuove", null, null, null, null,
                Map.of("accanto", "true"), Locale.ITALIAN, new RedirectAttributesModelMap());
        PlanBookController.PendingPlan remade = (PlanBookController.PendingPlan) session.getAttribute(PlanBookController.PENDING);
        assertThat(remade.request().besideOthers()).isTrue();
        assertThat(remade.request().hardBesideOk()).isTrue();

        controller.save("IMPROVE_SPORT", "Forza", "STRENGTH", null, "settimane", "8", null, null, null, null, null,
                null, (short) 3, null, null, null, null, null, null, "nuove", null, null, null, null,
                Map.of("accanto", "qualunque"), Locale.ITALIAN, new RedirectAttributesModelMap());
        assertThat(((PlanBookController.PendingPlan) session.getAttribute(PlanBookController.PENDING)).request().besideOthers())
                .as("un valore che non è una scelta vale come nessuno").isFalse();
    }

    /**
     * «Mettile lo stesso» e «Saltale» (30/11): la stessa richiesta con le sedute anche nei giorni occupati, o no, e la proposta
     * si rifà; niente si scrive. Con il sì, due dure insieme dove non c'è un altro modo la proposta le chiede; «Non metterle»
     * le salta. Una parola che non è una delle tre scelte è un 404, e senza proposta in attesa si torna al modulo.
     */
    @Test
    @DisplayName("«Mettile lo stesso» rifà la proposta con le sedute accanto, «Saltale» senza; niente si scrive")
    void besideIsAChoiceOnTheProposal() {
        assertThat(controller.beside("true", session, new RedirectAttributesModelMap())).as("senza proposta, al modulo")
                .isEqualTo("redirect:/piani/nuovo");
        send();
        assertThat(controller.beside("true", session, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/proposta");
        var pending = (PlanBookController.PendingPlan) session.getAttribute(PlanBookController.PENDING);
        assertThat(pending.request().besideOthers()).isTrue();
        assertThat(pending.request().hardBesideOk()).as("con il sì, le dure insieme si chiedono").isTrue();
        assertThat(controller.beside("senza-dure", session, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/proposta");
        pending = (PlanBookController.PendingPlan) session.getAttribute(PlanBookController.PENDING);
        assertThat(pending.request().besideOthers()).as("«Non metterle»: accanto lo stesso").isTrue();
        assertThat(pending.request().hardBesideOk()).as("ma senza due dure insieme").isFalse();
        assertThat(controller.beside("false", session, new RedirectAttributesModelMap())).isEqualTo("redirect:/piani/proposta");
        pending = (PlanBookController.PendingPlan) session.getAttribute(PlanBookController.PENDING);
        assertThat(pending.request().besideOthers()).isFalse();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.beside("forse", session,
                new RedirectAttributesModelMap())).isInstanceOf(app.myono.exception.NotFoundException.class);
        verify(book, never()).create(any(), any());
    }

    /**
     * L'interruttore della pagina del piano (30/11, Luca: cambiare idea dopo, senza rifare il piano): la scelta va al servizio,
     * che la mette sul piano e lo riscrive, e la pagina dice com'è andata con le righe di dopo il sì; un piano che non è uno
     * di quelli dice che non c'è più, e una parola che non è una scelta è un 404.
     */
    @Test
    @DisplayName("l'interruttore della pagina del piano: la scelta, le settimane riscritte, e le righe di com'è andata")
    void theSwitchOnThePlanRewritesIt() {
        var alongside = new app.myono.service.PlanCalendar.Alongside(5, List.of(),
                List.of(java.time.LocalDate.of(2026, 11, 30)));
        when(book.beside(ATHLETE, PLAN, app.myono.model.BesideChoice.WITHOUT_HARD))
                .thenReturn(java.util.Optional.of(new app.myono.service.PlanCalendar.Written(14, 1, 0, alongside)));
        var flash = new RedirectAttributesModelMap();
        assertThat(controller.besideOnThePlan(PLAN, "senza-dure", Locale.ITALIAN, flash)).isEqualTo("redirect:/piani/" + PLAN);
        Map<String, Object> said = new java.util.HashMap<>(flash.getFlashAttributes());
        assertThat(said).containsEntry("writtenCount", 14).containsEntry("droppedCount", 1).containsEntry("besideSaved", true);
        var beside = (PlanProposals.Beside) flash.getFlashAttributes().get("beside");
        assertThat(beside.sessions()).isEqualTo(5);
        assertThat(beside.hardSkipped()).containsExactly("lun 30 nov");

        when(book.beside(ATHLETE, PLAN, app.myono.model.BesideChoice.OFF)).thenReturn(java.util.Optional.empty());
        var gone = new RedirectAttributesModelMap();
        controller.besideOnThePlan(PLAN, "false", Locale.ITALIAN, gone);
        Map<String, Object> goneSaid = new java.util.HashMap<>(gone.getFlashAttributes());
        assertThat(goneSaid).containsEntry("planError", "trainingPlan.error.gone").doesNotContainKey("writtenCount");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.besideOnThePlan(PLAN, "forse", Locale.ITALIAN,
                new RedirectAttributesModelMap())).isInstanceOf(app.myono.exception.NotFoundException.class);
    }

    private PlanBookController withReader(app.myono.service.PlanNoteReader reader) {
        return new PlanBookController(book, programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.myono.service.WeekAvailabilityService.class), reader, proposals);
    }

    @Test
    @DisplayName("la proposta di un altro atleta, nella stessa sessione, non si conferma")
    void anotherAthletesProposalIsNotConfirmed() {
        send();
        when(currentUser.get()).thenReturn(new CurrentUser(UUID.randomUUID(), "l@example.com", "Luca", Role.USER));
        assertThat(controller.confirm(session, Locale.ITALIAN, new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/piani/nuovo");
        verify(book, never()).create(any(), any());
    }
}
