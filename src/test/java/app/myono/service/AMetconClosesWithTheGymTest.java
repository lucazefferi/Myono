package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

import app.myono.event.ActivityImportedEvent;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Scan S-073: il METCON del programma si chiude con la palestra.
 *
 * <p>Il programma scrive il METCON come TRAINING, e una seduta si chiudeva solo con un allenamento
 * dello stesso sport. Il tracker dell'app scrive sempre STRENGTH, e cosi' un orologio impostato su
 * «Forza» o «CrossFit»: il METCON risultava saltato ogni settimana. Con «HIIT» o «Cross training»
 * arriva TRAINING e lo chiudeva gia' - per questo la correzione non e' scrivere il METCON come
 * STRENGTH, che avrebbe rotto quel caso, ma lasciarlo chiudere a tutti e due.
 */
class AMetconClosesWithTheGymTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned;

    AMetconClosesWithTheGymTest() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        planned = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));
    }

    @Test
    @DisplayName("una seduta di forza fatta col tracker chiude il METCON del giorno")
    void theTrackerClosesTheMetcon() {
        PlannedSession metcon = plannedAs(SportType.TRAINING);
        Activity gym = workout("STRENGTH");
        when(activities.findByIdAndUserId(gym.getId(), ATHLETE)).thenReturn(Optional.of(gym));

        planned.onWorkoutRecorded(new ActivityImportedEvent(ATHLETE, gym.getId()));

        assertThat(metcon.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("scritto dopo l'allenamento, il METCON nasce chiuso anche lui")
    void writtenAfterItIsClosedToo() {
        PlannedSession metcon = plannedAs(SportType.TRAINING);
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(workout("WeightTraining")));

        planned.closeIfAlreadyDone(ATHLETE, TODAY);

        assertThat(metcon.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("con una seduta di forza e un METCON nello stesso giorno, la forza chiude la forza")
    void theExactDisciplineComesFirst() {
        PlannedSession metcon = plannedAs(SportType.TRAINING);
        PlannedSession strength = plannedAs(SportType.STRENGTH);
        Activity gym = workout("STRENGTH");
        when(activities.findByIdAndUserId(gym.getId(), ATHLETE)).thenReturn(Optional.of(gym));

        planned.onWorkoutRecorded(new ActivityImportedEvent(ATHLETE, gym.getId()));

        assertThat(strength.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(metcon.getStatus()).isEqualTo(PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("un HIIT non chiude la seduta di forza: non e' il giorno dei pesi")
    void aGenericWorkoutDoesNotCloseStrength() {
        assertThat(SportType.TRAINING.closes(SportType.STRENGTH)).isFalse();
        assertThat(SportType.STRENGTH.closes(SportType.TRAINING)).isTrue();
        assertThat(SportType.SWIMMING.closes()).containsExactly(SportType.SWIMMING);
    }

    private PlannedSession plannedAs(SportType sport) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, TODAY, null, null, (short) 45, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, sport,
                PlannedStatus.PLANNED)).thenReturn(List.of(session));
        return session;
    }

    private static Activity workout(String sport) {
        return new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-09-23T16:30:00Z"), sport);
    }
}
