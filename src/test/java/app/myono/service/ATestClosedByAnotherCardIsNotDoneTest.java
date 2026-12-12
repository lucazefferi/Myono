package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.RaceRun;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.model.WorkoutSession;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * The 12/12 report: «Oggi aveva il test di forza che non ho fatto, ho fatto una delle schede del piano, in chat mi dice che oggi
 * ho fatto il test e che ho caricato molto le gambe, ma non è assolutamente vero». «Parte alta B» closed the gym session of the
 * test's day (any gym closes the gym, 05/12), and the coach read that session as the test, done, with the test's schedule -
 * squat and deadlift - and the day's gym workout linked to the test as its run.
 */
class ATestClosedByAnotherCardIsNotDoneTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final UUID TEST_CARD = UUID.randomUUID();
    private static final UUID UPPER_B = UUID.randomUUID();

    private static WorkoutSession finished(UUID card, String name) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), ATHLETE, card, name);
        session.moveTo(LocalDateTime.of(TODAY, LocalTime.of(17, 17)).atZone(ROME).toInstant());
        session.finishAt(LocalDateTime.of(TODAY, LocalTime.of(18, 20)).atZone(ROME).toInstant(),
                LocalDateTime.of(TODAY, LocalTime.of(20, 0)).atZone(ROME).toInstant());
        return session;
    }

    private static PlannedSession theTestsGym(UUID card) {
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, TODAY, null, null, (short) 60, card, "Test di forza");
        gym.fulfilledBy(UUID.randomUUID());
        return gym;
    }

    private static String scheduleOfToday(PlannedSession row, List<WorkoutSession> ran, List<MarkedDates.Race> marked,
            TrainingPlanService cards) {
        PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(row));
        SessionLoads loads = mock(SessionLoads.class);
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of());
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        when(sessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(eq(ATHLETE), any(), any()))
                .thenReturn(ran);
        ScheduledSessions scheduled = new ScheduledSessions(planned, cards, loads, mock(ExerciseTrends.class), sessions,
                mock(TrainingPlanRepository.class), mock(NamedSports.class));
        StringBuilder text = new StringBuilder();
        scheduled.appendTo(text, ATHLETE, TODAY, ROME, marked);
        return text.toString();
    }

    private static List<MarkedDates.Race> strengthTest() {
        return List.of(new MarkedDates.Race(EventKind.TEST, SportType.STRENGTH, "Test di forza", TODAY, false));
    }

    @Test
    @DisplayName("il test chiuso da «Parte alta B»: il coach legge che il test non è stato fatto, e non la scheda del test")
    void theTestClosedByAnotherCardIsNotTheTest() {
        TrainingPlanService cards = mock(TrainingPlanService.class);
        String text = scheduleOfToday(theTestsGym(TEST_CARD), List.of(finished(UPPER_B, "Parte alta B")), strengthTest(),
                cards);

        assertThat(text)
                .contains("(today) STRENGTH, done\n  THE TEST \"Test di forza\" WAS NOT DONE: the session of its day was closed by"
                        + " \"Parte alta B\"")
                .doesNotContain("THIS SESSION IS THE TEST");
        verify(cards, never()).find(ATHLETE, TEST_CARD);
        verify(cards).find(ATHLETE, UPPER_B);
    }

    @Test
    @DisplayName("il test fatto con la sua scheda resta il test")
    void theTestsOwnCardIsTheTest() {
        String text = scheduleOfToday(theTestsGym(TEST_CARD), List.of(finished(TEST_CARD, "Test di forza")), strengthTest(),
                mock(TrainingPlanService.class));

        assertThat(text).contains("THIS SESSION IS THE TEST \"Test di forza\"").doesNotContain("WAS NOT DONE");
    }

    @Test
    @DisplayName("una seduta del piano chiusa da un'altra scheda: il coach legge quella fatta, non quella prevista")
    void anotherCardIsSaidAsTheOneDone() {
        UUID upperA = UUID.randomUUID();
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, TODAY, null, null, (short) 60, upperA, "Parte alta A");
        gym.fulfilledBy(UUID.randomUUID());
        TrainingPlanService cards = mock(TrainingPlanService.class);
        String text = scheduleOfToday(gym, List.of(finished(UPPER_B, "Parte alta B")), List.of(), cards);

        assertThat(text).contains("DONE WITH ANOTHER SCHEDULE: they did \"Parte alta B\" instead of the planned one.");
        verify(cards, never()).find(ATHLETE, upperA);
    }

    @Test
    @DisplayName("la palestra di «Parte alta B» non è la corsa del test di forza; quella della scheda del test sì")
    void theGymOfAnotherCardIsNotTheTestsRun() {
        AthleteEventView test = new AthleteEventView(UUID.randomUUID(), TODAY, EventKind.TEST, "Test di forza", "Test",
                SportType.STRENGTH, 0, null, (short) 60, null, false);
        ActivitySummary gym = new ActivitySummary(UUID.randomUUID(),
                LocalDateTime.of(TODAY, LocalTime.of(17, 17)).atZone(ROME).toInstant(), "STRENGTH", null, 3780, null,
                null, 120, null, null, 340, null, null, "IN_APP", null, null, null, null);

        assertThat(runOf(test, gym, List.of(finished(UPPER_B, "Parte alta B"))).linked()).isNull();
        assertThat(runOf(test, gym, List.of(finished(TEST_CARD, "Test di forza"))).linked()).isEqualTo(gym);
    }

    @Test
    @DisplayName("nei riquadri della Home la riga di oggi dice il test non fatto, senza la scheda del test")
    void theHomeLineSaysTheTestNotDone() {
        app.myono.dto.PlannedSessionView done = new app.myono.dto.PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
                TODAY, null, null, (short) 60, TEST_CARD, "Test di forza", null, app.myono.model.PlannedStatus.DONE, null,
                null);
        StringBuilder text = new StringBuilder();
        DashboardCommentService.appendTestNotRun(text, done, "\"Parte alta B\"", strengthTest());

        assertThat(text.toString()).isEqualTo("- TODAY (saturday): strength, done\n  THE TEST \"Test di forza\" WAS NOT DONE:"
                + " the session of its day was closed by \"Parte alta B\", which is not the test. Never say they did the test"
                + " or any of its lifts; speak only of what they did, shown below.\n");
    }

    private static RaceRun runOf(AthleteEventView test, ActivitySummary gym, List<WorkoutSession> ran) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
        when(activities.findOnDays(eq(ATHLETE), eq(List.of(TODAY)), eq(ROME), anyInt())).thenReturn(List.of(gym));
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        when(sessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(eq(ATHLETE), any(), any()))
                .thenReturn(ran);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        app.myono.model.TrainingPlan card = mock(app.myono.model.TrainingPlan.class);
        when(card.getId()).thenReturn(TEST_CARD);
        when(plans.findFirstByUserIdAndStrengthTestTrue(ATHLETE)).thenReturn(java.util.Optional.of(card));
        StrengthTestCard strength = new StrengthTestCard(plans, mock(TrainingPlanService.class), sessions, clock,
                mock(org.springframework.context.MessageSource.class));
        return new RaceRuns(activities, mock(AthleteEventRepository.class), clock, strength).forRaces(ATHLETE, List.of(test))
                .get(test.id());
    }
}
