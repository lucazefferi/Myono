package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.GymBuilder;
import app.hybrx.service.PlanBookService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;
import app.hybrx.util.RateLimiter;

/**
 * Eliminando un piano si scelgono gli eventi da eliminare con lui (Luca, 05/11, con il «Test di forza» rimasto nel foglio
 * «Collega» del piano nuovo: <i>«eliminando un piano si deve chiedere se eliminare anche gli eventi correlati o tenerli per
 * integrarli in piani futuri»</i>; e poi, con quattro eventi nel foglio: <i>«deve sempre chiedere di selezionare eventi del piano
 * da eliminare. Diversamente devono rimanere»</i>). Se ne vanno prima gli eventi spuntati, poi il piano (il legame se ne va con
 * il piano, e dopo non si saprebbe più quali erano); quelli non spuntati, e tutti senza una spunta, restano.
 */
class DeletingAPlanAsksAboutItsEventsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final PlanBookController controller;

    DeletingAPlanAsksAboutItsEventsTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new PlanBookController(mock(PlanBookService.class), programme, events, mock(PlannedSessionService.class),
                currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.hybrx.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.hybrx.service.WeekAvailabilityService.class));
        when(programme.deletePlan(ATHLETE, PLAN)).thenReturn(4);
    }

    @Test
    @DisplayName("gli eventi spuntati se ne vanno prima del piano, e solo loro")
    void theTickedEventsGoFirst() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        UUID ticked = UUID.randomUUID();
        when(events.forgetWithThePlan(ATHLETE, PLAN, List.of(ticked))).thenReturn(1);

        assertThat(controller.delete(PLAN, List.of(ticked.toString(), "non-un-id"), redirect)).isEqualTo("redirect:/piani");

        InOrder order = inOrder(events, programme);
        order.verify(events).forgetWithThePlan(ATHLETE, PLAN, List.of(ticked));
        order.verify(programme).deletePlan(ATHLETE, PLAN);
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("programme.plans.deletedWithEvents");
    }

    @Test
    @DisplayName("senza una spunta gli eventi restano tutti, per un piano futuro")
    void theEventsStay() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.delete(PLAN, null, redirect);
        controller.delete(PLAN, List.of(), new RedirectAttributesModelMap());

        verify(events, never()).forgetWithThePlan(any(), any(), anyCollection());
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("programme.plans.deleted");
    }
}
