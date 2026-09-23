package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.Activity;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * Una seduta scritta dopo l'allenamento, per lo stesso giorno, nasce fatta.
 *
 * <p><b>Scan S-079.</b> La chiusura avveniva solo all'arrivo di un allenamento. Pianificata dopo -
 * la corsa del mattino segnata la sera, trascinata su oggi dopo averla corsa, o riscritta da un
 * programma salvato all'ora di pranzo - la seduta restava aperta, e la home e il coach la dicevano
 * saltata in un giorno in cui l'atleta si era allenato.
 */
class AWorkoutAlreadyDoneClosesTheSessionTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    @Test
    @DisplayName("la corsa di stamattina chiude la corsa scritta stasera per oggi")
    void theMorningRunClosesTheSessionWrittenInTheEvening() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        Activity morningRun = new Activity(UUID.randomUUID(), ATHLETE,
                Instant.parse("2026-09-23T05:30:00Z"), "RUNNING");
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(morningRun));
        PlannedSession written = new PlannedSession(ATHLETE);
        written.describe(SportType.RUNNING, TODAY, null, null, (short) 45, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, SportType.RUNNING,
                PlannedStatus.PLANNED)).thenReturn(List.of(written));
        PlannedSessionService planned = new PlannedSessionService(sessions, activities,
                mock(TrainingPlanService.class), clock, mock(DashboardService.class),
                mock(MemoryService.class));

        planned.closeIfAlreadyDone(ATHLETE, TODAY);

        assertThat(written.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("un allenamento che chiude già un'altra seduta non ne chiude una seconda")
    void aClaimedWorkoutClosesNothingElse() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        Activity run = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-09-23T05:30:00Z"),
                "RUNNING");
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(run));
        when(sessions.findByUserIdAndDoneActivityId(ATHLETE, run.getId()))
                .thenReturn(List.of(new PlannedSession(ATHLETE)));
        PlannedSession second = new PlannedSession(ATHLETE);
        second.describe(SportType.RUNNING, TODAY, null, null, (short) 45, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, SportType.RUNNING,
                PlannedStatus.PLANNED)).thenReturn(List.of(second));

        new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class))
                .closeIfAlreadyDone(ATHLETE, TODAY);

        assertThat(second.getStatus()).isEqualTo(PlannedStatus.PLANNED);
    }
}
