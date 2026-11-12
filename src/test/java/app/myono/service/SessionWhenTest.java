package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * Saying when a workout actually happened.
 *
 * <p>Reported with a screenshot: a Friday gym session, written up on the Sunday, was listed as
 * Sunday's. It was not a rendering fault — the start was stamped the moment the athlete pressed the
 * button, and there was no way to say otherwise. Everything downstream is computed from that
 * timestamp, so the week, the volume, the readiness figure and every sentence the coach wrote about
 * them were wrong together, consistently, in a way that looked like the application simply
 * disagreeing with the athlete.
 *
 * <p>The two things worth pinning are the arithmetic and the refusals: moving a session must not
 * change how long it lasted, and a date that cannot be true must not be stored, because this is the
 * field everything else is derived from.
 */
class SessionWhenTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionRepository sessions;
    private InAppWorkoutHistory history;
    private WorkoutSessionService service;

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        history = mock(InAppWorkoutHistory.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ROME);

        service = new WorkoutSessionService(
                sessions, mock(TrainingPlanRepository.class), mock(IdGenerator.class),
                mock(GymCoachService.class), history, clock, mock(TransactionTemplate.class), new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class),
                mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));
    }

    /**
     * A finished session that ran for roughly {@code length} and ended just now.
     *
     * <p>{@code finish()} stamps the current moment, so the length is set by starting that far back
     * rather than by writing the end - which is also how a real session gets its length.
     */
    private WorkoutSession finishedSession(Duration length) {
        WorkoutSession session = new WorkoutSession(sessionId, athlete, UUID.randomUUID(), "A-Forza");
        session.moveTo(Instant.now().minus(length));
        session.finish();
        return session;
    }

    private void onFile(WorkoutSession session) {
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
    }

    /** A wall clock the athlete could plausibly type: a couple of days ago, in the evening. */
    private static LocalDateTime twoEveningsAgo() {
        return ZonedDateTime.now(ROME).minusDays(2).withHour(18).withMinute(30)
                .withSecond(0).withNano(0).toLocalDateTime();
    }

    /**
     * The reported case, and the one piece of arithmetic that matters.
     *
     * <p>Moving the day must move the finish by the same amount. Duration is derived from the two
     * timestamps — nothing stores it — so moving only the start would turn a ninety-minute workout
     * into a two-day one, in the activity history, in the calories, and in every figure built on
     * them.
     */
    @Test
    @DisplayName("moving a session to another day keeps its length")
    void movingKeepsTheDuration() {
        WorkoutSession session = finishedSession(Duration.ofMinutes(90));
        onFile(session);
        // The length as it actually is, rather than the length asked for: finish() stamps the
        // current moment, so the two differ by however long the line above took to run. Comparing
        // before with after is the property under test anyway - the duration does not change.
        Duration lasted = Duration.between(session.getStartedAt(), session.getFinishedAt());

        assertThat(service.moveTo(athlete, sessionId, twoEveningsAgo())).isTrue();

        assertThat(Duration.between(session.getStartedAt(), session.getFinishedAt()))
                .as("the workout lasted what it lasted; only the day changed")
                .isEqualTo(lasted);
        assertThat(session.getStartedAt().atZone(ROME).toLocalDateTime())
                .isEqualTo(twoEveningsAgo());
    }

    /**
     * The wall clock is read in the athlete's zone.
     *
     * <p>"Venerdì alle 18:30" is a different instant in Rome and in Denver, and the server's own
     * zone is neither of them. This is the same rule the rest of the application follows and the one
     * whose absence had the coach reporting yesterday's date for an evening run.
     */
    @Test
    @DisplayName("the time typed is the athlete's wall clock, not the server's")
    void theWallClockIsTheAthletes() {
        WorkoutSession session = finishedSession(Duration.ofMinutes(45));
        onFile(session);
        LocalDateTime typed = twoEveningsAgo();

        service.moveTo(athlete, sessionId, typed);

        assertThat(session.getStartedAt()).isEqualTo(typed.atZone(ROME).toInstant());
    }

    /**
     * The activity built from the session moves with it.
     *
     * <p>Otherwise the correction fixes the gym history and leaves the activity history on the old
     * date: one workout, two screens, two days — which reads as two workouts and would double the
     * week's session count.
     */
    @Test
    @DisplayName("the activity built from the session is moved too")
    void theCompanionActivityFollows() {
        WorkoutSession session = finishedSession(Duration.ofMinutes(60));
        onFile(session);

        service.moveTo(athlete, sessionId, twoEveningsAgo());

        verify(history).moveTo(athlete, session);
    }

    /**
     * The future is refused, not clamped.
     *
     * <p>Storing a date nobody chose, in the field the whole dashboard is computed from, is worse
     * than the mistake being corrected — and the athlete would have no way of knowing it happened.
     */
    @Test
    @DisplayName("a session cannot be moved into the future")
    void theFutureIsRefused() {
        WorkoutSession session = finishedSession(Duration.ofMinutes(60));
        onFile(session);
        Instant before = session.getStartedAt();

        assertThat(service.moveTo(athlete, sessionId,
                ZonedDateTime.now(ROME).plusHours(2).toLocalDateTime())).isFalse();

        assertThat(session.getStartedAt()).as("nothing moved").isEqualTo(before);
        verify(history, never()).moveTo(any(), any());
    }

    /** And so is a date far enough back to be a typo rather than a correction. */
    @Test
    @DisplayName("a session cannot be moved more than a year back")
    void theDistantPastIsRefused() {
        WorkoutSession session = finishedSession(Duration.ofMinutes(60));
        onFile(session);

        assertThat(service.moveTo(athlete, sessionId,
                ZonedDateTime.now(ROME).minusYears(1).minusDays(1).toLocalDateTime())).isFalse();
    }

    /**
     * Somebody else's session is not found, which is the same answer as one that does not exist.
     *
     * <p>Every route that takes an id is scoped to its owner; this one writes, so it matters more
     * than most.
     */
    @Test
    @DisplayName("a session belonging to another athlete cannot be moved")
    void anotherAthletesSessionIsRefused() {
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.empty());

        assertThat(service.moveTo(athlete, sessionId, twoEveningsAgo())).isFalse();
        verify(history, never()).moveTo(any(), any());
    }

    /** Nothing typed is not a correction. It must not be treated as "move it to the epoch". */
    @Test
    @DisplayName("an empty date changes nothing")
    void anEmptyDateIsIgnored() {
        assertThat(service.moveTo(athlete, sessionId, null)).isFalse();
        verify(sessions, never()).findByIdAndUserId(any(), any());
    }

    /**
     * A session still running has no finish to move.
     *
     * <p>It is stamped when it ends, from the corrected start, so there is nothing to keep in step
     * and nothing lost by there being nothing to move.
     */
    @Test
    @DisplayName("an unfinished session moves its start and gains no finish")
    void anUnfinishedSessionKeepsNoFinish() {
        WorkoutSession session = new WorkoutSession(sessionId, athlete, UUID.randomUUID(), "A");
        onFile(session);

        assertThat(service.moveTo(athlete, sessionId, twoEveningsAgo())).isTrue();

        assertThat(session.getFinishedAt()).isNull();
        assertThat(session.getStartedAt()).isEqualTo(twoEveningsAgo().atZone(ROME).toInstant());
    }
}
