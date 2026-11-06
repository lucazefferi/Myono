package app.hybrx.controller;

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

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.GymBuilder;
import app.hybrx.service.PlanBookService;
import app.hybrx.service.PlanProposals;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;
import app.hybrx.util.RateLimiter;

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
        controller = new PlanBookController(book, programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.hybrx.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.hybrx.service.WeekAvailabilityService.class), null, proposals);
        PlanBookService.Outcome created = new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0);
        when(proposals.propose(any(), any(), any())).thenReturn(new PlanProposals.Proposal(created, null, List.of()));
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
