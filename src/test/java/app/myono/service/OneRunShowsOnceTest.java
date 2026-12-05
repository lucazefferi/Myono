package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Una corsa che chiude due sedute di corsa si vede una volta sola.
 *
 * <p><b>Il difetto</b> (Luca, 05/12, con la settimana della Home): due corse in programma sabato - la sua e le Ripetute
 * spostate lì dopo la corsa - una corsa fatta, e la colonna mostrava due corse con la spunta: <i>«me ne risultano chiuse
 * due»</i>. Dal 05/12 una corsa chiude tutte le sedute di corsa del giorno (DECISIONI 2026-12-05 (1)), e chiude giusto;
 * scelto da Luca (la «B»): la regola resta, e l'agenda («La tua settimana») mostra una seduta sola per allenamento. La
 * settimana della Home ne mostrava già una per sport.
 */
class OneRunShowsOnceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 5);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions, activities,
            mock(TrainingPlanService.class), clock, mock(DashboardService.class),
            mock(MemoryService.class));

    private PlannedSession run(UUID closedBy) {
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, SATURDAY, null, null, (short) 45, null, null);
        if (closedBy != null) {
            run.fulfilledBy(closedBy);
        }
        return run;
    }

    private void saturdayHas(PlannedSession... booked) {
        when(clock.today(ATHLETE)).thenReturn(SATURDAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(booked));
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of());
    }

    private List<PlannedSessionView> saturdayOnTheAgenda() {
        return planned.week(ATHLETE, 0).stream()
                .filter(day -> day.day().equals(SATURDAY)).findFirst().orElseThrow().sessions();
    }

    @Test
    @DisplayName("una corsa, due sedute di corsa chiuse: una corsa fatta nell'agenda")
    void oneRunOneTick() {
        UUID theRun = UUID.randomUUID();
        PlannedSession ownRun = run(theRun);
        PlannedSession intervals = run(theRun);
        saturdayHas(ownRun, intervals);

        assertThat(saturdayOnTheAgenda()).extracting(PlannedSessionView::id)
                .as("nell'agenda una sola, la prima dell'elenco")
                .containsExactly(ownRun.getId());
    }

    @Test
    @DisplayName("due corse fatte che chiudono una seduta ciascuna restano due")
    void twoRunsTwoTicks() {
        saturdayHas(run(UUID.randomUUID()), run(UUID.randomUUID()));

        assertThat(saturdayOnTheAgenda()).hasSize(2);
    }

    @Test
    @DisplayName("una seduta di corsa ancora da fare accanto a una chiusa resta: si nasconde solo un doppione chiuso")
    void anOpenOneStays() {
        saturdayHas(run(UUID.randomUUID()), run(null));

        assertThat(saturdayOnTheAgenda()).hasSize(2);
    }
}
