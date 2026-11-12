package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.event.ActivitySportChanged;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Lo sport di un allenamento cambia, e la seduta in programma che chiude si rifà (10/10).
 *
 * <p>L'orologio arriva prima di «Termina» con il nome che gli dà il dispositivo - allenamento generico, corsa - e chiude
 * (o non chiude) una seduta con quello. Poi la scheda Hyrox si unisce e gli dà il suo sport: senza questa regola la
 * seduta Hyrox in programma restava da fare, e la corsa di quel giorno risultava fatta.
 */
class TheSessionFollowsTheWorkoutsSportTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned;

    TheSessionFollowsTheWorkoutsSportTest() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        planned = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));
    }

    @Test
    @DisplayName("l'orologio arrivato come allenamento generico non chiudeva l'Hyrox: diventato Hyrox, lo chiude")
    void aWorkoutThatClosedNothingClosesItsSession() {
        PlannedSession hyrox = open(SportType.HYROX);
        Activity workout = workout(SportType.HYROX);

        planned.onWorkoutSportChanged(new ActivitySportChanged(ATHLETE, workout.getId()));

        assertThat(hyrox.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(hyrox.getDoneActivityId()).isEqualTo(workout.getId());
    }

    @Test
    @DisplayName("l'orologio arrivato come corsa aveva chiuso la corsa: diventato Hyrox, la corsa torna da fare")
    void aSessionTheNewSportDoesNotCloseReopens() {
        Activity workout = workout(SportType.HYROX);
        PlannedSession run = closedBy(SportType.RUNNING, workout);
        PlannedSession hyrox = open(SportType.HYROX);

        planned.onWorkoutSportChanged(new ActivitySportChanged(ATHLETE, workout.getId()));

        assertThat(run.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(hyrox.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("palestra e Hyrox in programma: l'orologio come palestra aveva chiuso la palestra, la scheda Hyrox si sposta")
    void theExactSportComesFirst() {
        Activity workout = workout(SportType.HYROX);
        PlannedSession gym = closedBy(SportType.STRENGTH, workout);
        PlannedSession hyrox = open(SportType.HYROX);

        planned.onWorkoutSportChanged(new ActivitySportChanged(ATHLETE, workout.getId()));

        assertThat(hyrox.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(gym.getStatus()).as("la palestra non è stata fatta").isEqualTo(PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("una seduta che lo sport chiude ancora, e nessuna migliore, resta com'è")
    void aSessionStillClosedStays() {
        Activity workout = workout(SportType.STRENGTH);
        PlannedSession hyrox = closedBy(SportType.HYROX, workout);

        planned.onWorkoutSportChanged(new ActivitySportChanged(ATHLETE, workout.getId()));

        assertThat(hyrox.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(hyrox.getDoneActivityId()).isEqualTo(workout.getId());
    }

    private PlannedSession open(SportType sport) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, TODAY, null, null, (short) 60, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, sport, PlannedStatus.PLANNED))
                .thenReturn(List.of(session));
        return session;
    }

    private PlannedSession closedBy(SportType sport, Activity workout) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, TODAY, null, null, (short) 60, null, null);
        session.fulfilledBy(workout.getId());
        when(sessions.findByUserIdAndDoneActivityId(ATHLETE, workout.getId())).thenReturn(List.of(session));
        return session;
    }

    private Activity workout(SportType sport) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-10-10T16:30:00Z"), sport.id());
        when(activities.findByIdAndUserId(activity.getId(), ATHLETE)).thenReturn(Optional.of(activity));
        return activity;
    }
}
