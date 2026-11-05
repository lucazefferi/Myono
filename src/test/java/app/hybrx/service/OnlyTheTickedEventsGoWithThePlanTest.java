package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AthleteEvent;
import app.hybrx.repository.AthleteEventRepository;

/**
 * Eliminando un piano se ne vanno solo le date spuntate (Luca, 05/11: <i>«deve sempre chiedere di selezionare eventi del piano da
 * eliminare. Diversamente devono rimanere»</i>). E solo fra quelle che vanno con il piano: un id spuntato a mano che non è fra
 * loro - di un altro piano, già corso - non tocca niente.
 */
class OnlyTheTickedEventsGoWithThePlanTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 5);

    private final AthleteEventRepository events = mock(AthleteEventRepository.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final AthleteEventService service;
    private final AthleteEvent strength = event();
    private final AthleteEvent fiveK = event();

    OnlyTheTickedEventsGoWithThePlanTest() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        service = new AthleteEventService(events, clock, dashboard, mock(AthleteResultService.class), mock(RaceRuns.class));
        when(events.goingWithThePlan(ATHLETE, PLAN, TODAY)).thenReturn(List.of(strength, fiveK));
    }

    private static AthleteEvent event() {
        AthleteEvent event = mock(AthleteEvent.class);
        when(event.getId()).thenReturn(UUID.randomUUID());
        return event;
    }

    @Test
    @DisplayName("se ne va lo spuntato, il non spuntato resta, e un id estraneo non conta")
    void onlyTheTicked() {
        int gone = service.forgetWithThePlan(ATHLETE, PLAN, List.of(strength.getId(), UUID.randomUUID()));

        assertThat(gone).isEqualTo(1);
        verify(events).deleteAll(List.of(strength));
        verify(dashboard).invalidate(ATHLETE);
    }

    @Test
    @DisplayName("senza una spunta non se ne va niente")
    void nothingTicked() {
        assertThat(service.forgetWithThePlan(ATHLETE, PLAN, List.of())).isZero();
        assertThat(service.forgetWithThePlan(ATHLETE, PLAN, List.of(UUID.randomUUID()))).isZero();

        verify(events, never()).deleteAll(any());
    }
}
