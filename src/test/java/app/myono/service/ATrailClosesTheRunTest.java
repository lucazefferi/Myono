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

import app.myono.dto.PlannedSessionView;
import app.myono.event.ActivityImportedEvent;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Luca, 13/10: <i>«Fa in modo che un allenamento di trail running sia equiparato a un allenamento di corsa. Io oggi ho in
 * programma la corsa, ma faccio trail running e deve comunque considerarla come eseguita nel programma di allenamento.
 * Stesso discorso per trekking e camminata normale»</i>.
 *
 * <p>Corsa e trail si chiudono a vicenda, camminata e trekking anche, con lo sport esatto per primo: un trail con una
 * corsa e un trail in programma lo stesso giorno chiude il trail. Le altre discipline restano com'erano.
 */
class ATrailClosesTheRunTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 13);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned;

    ATrailClosesTheRunTest() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        planned = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));
    }

    @Test
    @DisplayName("corsa e trail si chiudono a vicenda, camminata e trekking anche; lo sport esatto per primo")
    void theFamilies() {
        assertThat(SportType.RUNNING.closes()).containsExactly(SportType.RUNNING, SportType.TRAIL);
        assertThat(SportType.TRAIL.closes()).containsExactly(SportType.TRAIL, SportType.RUNNING);
        assertThat(SportType.WALKING.closes()).containsExactly(SportType.WALKING, SportType.HIKING);
        assertThat(SportType.HIKING.closes()).containsExactly(SportType.HIKING, SportType.WALKING);
        assertThat(SportType.SWIMMING.closes()).containsExactly(SportType.SWIMMING);
        assertThat(SportType.RUNNING.closes(SportType.WALKING)).as("una corsa non è una camminata").isFalse();
    }

    @Test
    @DisplayName("la corsa in programma, un trail fatto: la corsa è fatta")
    void aTrailClosesTheRun() {
        PlannedSession run = plannedAs(SportType.RUNNING);
        recorded("TrailRun");

        assertThat(run.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("la camminata in programma, un trekking fatto: fatta; e al contrario")
    void aHikeClosesTheWalk() {
        PlannedSession walk = plannedAs(SportType.WALKING);
        recorded("Hike");
        assertThat(walk.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    /** Luca, 05/12: «Corsa normale chiude qualsiasi seduta di corsa» - due sedute di corsa quel giorno, una corsa: tutte e due. */
    @Test
    @DisplayName("due sedute di corsa in programma (ripetute e lento), una corsa normale fatta: chiude tutte e due")
    void oneRunClosesEveryRun() {
        PlannedSession intervals = new PlannedSession(ATHLETE);
        intervals.describe(SportType.RUNNING, TODAY, null, null, (short) 50, null, null);
        PlannedSession easy = new PlannedSession(ATHLETE);
        easy.describe(SportType.RUNNING, TODAY, null, null, (short) 40, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, SportType.RUNNING,
                PlannedStatus.PLANNED)).thenReturn(List.of(intervals, easy));
        recorded("Run");

        assertThat(intervals.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(easy.getStatus()).isEqualTo(PlannedStatus.DONE);
    }

    @Test
    @DisplayName("una corsa e un trail in programma, un trail fatto: chiude il trail, la corsa resta da fare")
    void theExactSportFirst() {
        PlannedSession run = plannedAs(SportType.RUNNING);
        PlannedSession trail = plannedAs(SportType.TRAIL);
        recorded("TrailRun");

        assertThat(trail.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(run.getStatus()).isEqualTo(PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("dal vivo: un trail senza seduta di trail prende la corsa di oggi, come quando si salva")
    void theLiveRunTakesTheSameSession() {
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null, null,
                null, null, null, null, PlannedStatus.PLANNED, null, null);
        assertThat(PlannedSessionService.closedByALiveRun(List.of(run), SportType.TRAIL)).contains(run);
        assertThat(PlannedSessionService.closedByALiveRun(List.of(run), SportType.SWIMMING)).isEmpty();
    }

    private void recorded(String sport) {
        Activity workout = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-10-13T07:30:00Z"), sport);
        when(activities.findByIdAndUserId(workout.getId(), ATHLETE)).thenReturn(Optional.of(workout));
        planned.onWorkoutRecorded(new ActivityImportedEvent(ATHLETE, workout.getId()));
    }

    private PlannedSession plannedAs(SportType sport) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, TODAY, null, null, (short) 45, null, null);
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, TODAY, sport,
                PlannedStatus.PLANNED)).thenReturn(List.of(session));
        return session;
    }
}
