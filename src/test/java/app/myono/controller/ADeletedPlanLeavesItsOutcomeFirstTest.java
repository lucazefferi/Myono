package app.myono.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanOutcomes;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.service.UserService;
import app.myono.util.RateLimiter;

/**
 * «Elimina» on a plan writes its outcome before anything goes (26/12, DA-FARE §134 A): the ticked dates take the race and the
 * tests with them, and the deletion takes the link of the done sessions, so written after they would say nothing.
 */
class ADeletedPlanLeavesItsOutcomeFirstTest {

    @Test
    @DisplayName("prima l'esito, poi le date spuntate, poi il piano")
    void theOutcomeComesFirst() {
        UUID athlete = UUID.randomUUID();
        UUID plan = UUID.randomUUID();
        UUID race = UUID.randomUUID();
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Ada", Role.USER));
        ProgrammeService programme = mock(ProgrammeService.class);
        AthleteEventService events = mock(AthleteEventService.class);
        PlanOutcomes outcomes = mock(PlanOutcomes.class);
        PlanBookController controller = new PlanBookController(mock(PlanBookService.class), programme, events,
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.myono.service.WeekAvailabilityService.class), mock(app.myono.service.PlanNoteReader.class), null,
                mock(UserService.class));
        controller.writeOutcomesWith(outcomes);

        controller.delete(plan, List.of(race.toString()), new RedirectAttributesModelMap());

        InOrder order = inOrder(outcomes, events, programme);
        order.verify(outcomes).beforeDeleting(athlete, plan);
        order.verify(events).forgetWithThePlan(eq(athlete), eq(plan), anyList());
        order.verify(programme).deletePlan(athlete, plan);
    }

    @Test
    @DisplayName("senza date spuntate l'esito viene comunque prima del piano")
    void evenWithoutTickedDates() {
        UUID athlete = UUID.randomUUID();
        UUID plan = UUID.randomUUID();
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Ada", Role.USER));
        ProgrammeService programme = mock(ProgrammeService.class);
        PlanOutcomes outcomes = mock(PlanOutcomes.class);
        PlanBookController controller = new PlanBookController(mock(PlanBookService.class), programme,
                mock(AthleteEventService.class), mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class),
                new RateLimiter(), 30, mock(app.myono.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.myono.service.WeekAvailabilityService.class), mock(app.myono.service.PlanNoteReader.class), null,
                mock(UserService.class));
        controller.writeOutcomesWith(outcomes);

        controller.delete(plan, null, new RedirectAttributesModelMap());

        InOrder order = inOrder(outcomes, programme);
        order.verify(outcomes).beforeDeleting(any(), any());
        order.verify(programme).deletePlan(athlete, plan);
    }
}
