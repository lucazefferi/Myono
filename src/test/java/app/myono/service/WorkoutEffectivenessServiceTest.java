package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.ActivityFilter;
import app.myono.dto.ActivitySummary;
import app.myono.dto.GymCoachReply;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.model.WorkoutEffectiveness;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityRepository;

/**
 * The grade on the last-session card: when it is asked for, when it is not, and what it is given.
 *
 * <p>Two things are being protected here, and neither is the arithmetic — there is none.
 *
 * <p>The first is the athlete's money. This costs a model call, so it happens once per workout and
 * never again, and it does not happen at all for a session there is nothing to compare with. A test
 * is the only place that can say "and no call was made".
 *
 * <p>The second is the answer itself. The whole point of the feature is that the grade is relative
 * to <em>this</em> athlete — their 6 km at 6:32/km is a good session because they usually run 5 km —
 * so the prompt has to carry their earlier sessions in the same sport. A prompt without them would
 * still produce a word, and the word would be a judgement against runners in general.
 */
class WorkoutEffectivenessServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();
    private static final Instant WHEN = Instant.parse("2026-08-02T17:34:00Z");

    private ActivityRepository activities;
    private ActivityQueryRepository history;
    private OneShotCoach coach;
    private WorkoutEffectivenessService service;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        history = mock(ActivityQueryRepository.class);
        coach = mock(OneShotCoach.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ZoneId.of("Europe/Rome"));
        service = new WorkoutEffectivenessService(activities, history, coach, clock,
                new AthleteNotes(mock(MemoryService.class)));
    }

    @Test
    @DisplayName("the coach's word is stored, so the second visit costs nothing")
    void theGradeIsWrittenOnce() {
        givenTheRun();
        givenEarlierRuns(3);
        givenTheCoachAnswers("BUONA");

        assertThat(service.grade(ATHLETE, WORKOUT)).isEqualTo(WorkoutEffectiveness.GOOD);
        verify(activities).recordEffectiveness(WORKOUT, ATHLETE, WorkoutEffectiveness.GOOD);
    }

    @Test
    @DisplayName("a workout already graded is not graded again")
    void anAlreadyGradedWorkoutIsNotReassessed() {
        Activity run = givenTheRun();
        run.setEffectiveness(WorkoutEffectiveness.EXCELLENT);

        assertThat(service.grade(ATHLETE, WORKOUT)).isEqualTo(WorkoutEffectiveness.EXCELLENT);
        verify(coach, never()).askForAdvice(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("one earlier session is not a trend, and nothing is asked")
    void tooLittleHistoryCostsNothing() {
        givenTheRun();
        givenEarlierRuns(1);

        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();
        verify(coach, never()).askForAdvice(any(), anyString(), anyString(), anyString(), any());
        assertThat(service.ratingFor(ATHLETE, ungraded()).pending())
                .as("and the card must not offer to ask on every single page load")
                .isFalse();
    }

    @Test
    @DisplayName("another athlete's workout id grades nothing and spends nothing")
    void aForeignWorkoutIsNotGraded() {
        when(activities.findByIdAndUserId(WORKOUT, ATHLETE)).thenReturn(Optional.empty());

        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();
        assertThat(service.ratingFor(ATHLETE, (ActivitySummary) null).exists()).isFalse();
        verify(coach, never()).askForAdvice(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("an answer that is not one of the five words stores nothing")
    void anUnusableAnswerIsNotStored() {
        givenTheRun();
        givenEarlierRuns(3);
        givenTheCoachAnswers("I would need more context to judge this session.");

        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();
        verify(activities, never()).recordEffectiveness(any(), any(), any());
    }

    @Test
    @DisplayName("a coach who cannot answer stores nothing and leaves the tile empty")
    void aRefusalIsNotAGrade() {
        givenTheRun();
        givenEarlierRuns(3);
        when(coach.askForAdvice(any(), anyString(), anyString(), anyString(), any()))
                .thenReturn(GymCoachReply.unavailable("dashboard.comment.error.dailyCap"));

        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();
        verify(activities, never()).recordEffectiveness(any(), any(), any());
    }

    /**
     * The athlete's example, as a prompt. Their earlier runs are 5 km; this one is 6 km at a slower
     * pace. Both facts have to be in front of the coach or the grade is a judgement about running in
     * general.
     */
    @Test
    @DisplayName("the prompt carries this session and the athlete's earlier ones in the same sport")
    void thePromptIsAboutThisAthlete() {
        givenTheRun();
        givenEarlierRuns(3);
        givenTheCoachAnswers("GOOD");

        service.grade(ATHLETE, WORKOUT);

        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(coach).askForAdvice(eq(ATHLETE), anyString(), anyString(), context.capture(), any());
        assertThat(context.getValue())
                .contains("THE SESSION TO GRADE")
                .contains("6.0 km")
                .contains("6:32 per km")
                .contains("THEIR EARLIER RUNNING AND TRAIL SESSIONS")
                .contains("5.0 km");
    }

    /**
     * Scan S-054: an answer that is not one of the five words was neither stored nor remembered, so
     * every visit to the home asked again - one completion per page load until the advice allowance
     * ran out. The same shape as S-001, in small. It is asked once a day now.
     */
    /**
     * The same for an answer the check withheld: it was paid, and the reason it was withheld does not
     * go away on the next visit. Five visits were five completions (scan, giro 5).
     */
    @Test
    @DisplayName("a withheld answer is not asked again on the next page load")
    void aWithheldAnswerIsNotAskedAgainAtOnce() {
        givenTheRun();
        givenEarlierRuns(3);
        when(coach.askForAdvice(any(), anyString(), anyString(), anyString(), any()))
                .thenReturn(GymCoachReply.unavailable(CoachTopicPolicy.WITHHELD_KEY));

        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();
        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();

        verify(coach, times(1)).askForAdvice(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("an answer that cannot be read is not asked again on the next page load")
    void anUnreadableAnswerIsNotAskedAgainAtOnce() {
        givenTheRun();
        givenEarlierRuns(3);
        givenTheCoachAnswers("Difficile dirlo da qui, servono altri dati.");

        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();
        assertThat(service.grade(ATHLETE, WORKOUT)).isNull();

        verify(coach, times(1)).askForAdvice(any(), anyString(), anyString(), anyString(), any());
        verify(activities, never()).recordEffectiveness(any(), any(), any());
    }

    @Test
    @DisplayName("only sessions that came before it count as its history")
    void laterSessionsAreNotItsTrend() {
        givenTheRun();
        // A backfill lands a fortnight at once and a file uploaded today can be last month's race,
        // so the rows above this one in the list are not the same set as what it came after - and
        // only the second set is a trend.
        when(history.findNewest(eq(ATHLETE), any(ActivityFilter.class), anyInt()))
                .thenReturn(List.of(earlierRun(-2), earlierRun(-1), earlierRun(5)));

        assertThat(service.ratingFor(ATHLETE, ungraded()).pending())
                .as("one genuinely earlier session is not enough to judge against")
                .isFalse();
    }

    @Test
    @DisplayName("the history is read for the same sport, not for everything the athlete does")
    void theComparisonIsWithinTheSport() {
        givenTheRun();
        givenEarlierRuns(3);
        givenTheCoachAnswers("GOOD");

        service.grade(ATHLETE, WORKOUT);

        ArgumentCaptor<ActivityFilter> filter = ArgumentCaptor.forClass(ActivityFilter.class);
        verify(history, times(2)).findNewest(eq(ATHLETE), filter.capture(), anyInt());
        assertThat(filter.getAllValues()).extracting(ActivityFilter::sportType)
                .as("a gym session is no evidence about a run; a trail is (13/10)")
                .containsExactly(SportType.RUNNING.id(), SportType.TRAIL.id());
    }

    /**
     * Luca, 13/10, con un trail scritto a mano senza la casella della qualità: di trail ne aveva pochi, e il voto si
     * chiede solo con due allenamenti dello stesso sport prima. Il trail si paragona anche con le corse, e il trekking con
     * le camminate - lo stesso giorno in cui si chiudono a vicenda nel programma.
     */
    @Test
    @DisplayName("a trail is graded against the runs before it too")
    void aTrailHasTheRunsAsItsHistory() {
        ActivitySummary trail = new ActivitySummary(WORKOUT, WHEN, SportType.TRAIL.id(), null,
                2029, 6000.0, 338.0, null, null, null, null, null, null, "MANUAL", null, null, null, null);
        when(history.findNewest(eq(ATHLETE), any(ActivityFilter.class), anyInt())).thenAnswer(asked ->
                SportType.RUNNING.id().equals(asked.<ActivityFilter>getArgument(1).sportType())
                        ? List.of(earlierRun(1), earlierRun(3)) : List.of());

        assertThat(service.ratingFor(ATHLETE, trail).pending()).isTrue();
    }

    /**
     * Il trail si legge con la salita e il cuore, non al passo della strada (16/10). Luca, con «Discreta» su un trail di
     * 4 km: <i>«deve anche considerare che il fondo e lo sforzo è diverso»</i>. Le corse paragonate dicono di essere
     * corse, il trail la sua salita, e le regole lo dicono al modello.
     */
    @Test
    @DisplayName("un trail paragonato alle corse: ogni riga dice il suo sport, la salita c'è, e le regole lo spiegano")
    void aTrailIsReadWithItsGroundAndClimb() {
        Activity trail = new Activity(WORKOUT, ATHLETE, WHEN, SportType.TRAIL.id());
        trail.setDistanceMeters(new BigDecimal("4020.0"));
        trail.setDurationSeconds(1471);
        trail.setAvgPaceSecondsPerKm(new BigDecimal("366.0"));
        trail.setAvgHr((short) 147);
        trail.setElevationGainMeters(new BigDecimal("68.4"));
        when(activities.findByIdAndUserId(WORKOUT, ATHLETE)).thenReturn(Optional.of(trail));
        givenEarlierRuns(3);
        givenTheCoachAnswers("GOOD");

        service.grade(ATHLETE, WORKOUT);

        ArgumentCaptor<String> rules = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(coach).askForAdvice(eq(ATHLETE), anyString(), rules.capture(), context.capture(), any());
        assertThat(rules.getValue()).contains("Never judge a trail's pace one")
                .contains("to one against a road run");
        assertThat(context.getValue()).contains("- Climb: 68 m").contains("TRAIL AND RUNNING SESSIONS")
                .contains("- RUNNING, ");
    }

    /** 6 km at 6:32/km, which is the run on the athlete's own screenshot. */
    /**
     * Il tempo che il coach legge è quello in movimento, non il trascorso con le pause.
     *
     * <p>Davide, 25/09, con una ripetuta: «ho stoppato il timer nei riposi tra ripetute. Garmin legge
     * effettivi 28 min ma app prende il tempo totale». Il passo era già sul tempo in movimento, la
     * durata no: il coach leggeva 36 minuti accanto a un passo da 28.
     */
    @Test
    @DisplayName("the coach reads the moving time, not the elapsed one with the rests")
    void theCoachReadsTheMovingTime() {
        Activity run = givenTheRun();
        run.setDurationSeconds(2183);
        run.setMovingTimeSeconds(1739);
        givenEarlierRuns(3);
        givenTheCoachAnswers("GOOD");

        service.grade(ATHLETE, WORKOUT);

        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(coach).askForAdvice(eq(ATHLETE), anyString(), anyString(), context.capture(), any());
        assertThat(context.getValue()).contains("- Duration: 28 minutes").doesNotContain("36 minutes");
    }

    private Activity givenTheRun() {
        Activity run = new Activity(WORKOUT, ATHLETE, WHEN, SportType.RUNNING.id());
        run.setDistanceMeters(new BigDecimal("6000.0"));
        run.setDurationSeconds(2352);
        run.setAvgPaceSecondsPerKm(new BigDecimal("392.0"));
        run.setAvgHr((short) 161);
        when(activities.findByIdAndUserId(WORKOUT, ATHLETE)).thenReturn(Optional.of(run));
        return run;
    }

    /** That many 5 km runs, all before the one being graded. */
    private void givenEarlierRuns(int howMany) {
        when(history.findNewest(eq(ATHLETE), any(ActivityFilter.class), anyInt()))
                .thenReturn(java.util.stream.IntStream.rangeClosed(1, howMany)
                        .mapToObj(days -> earlierRun(days))
                        .toList());
    }

    /**
     * The session being graded, as the card reads it: a summary carrying no grade yet.
     *
     * <p>The card takes the row it already has rather than an id, which is the whole point of the
     * change — asking by id meant a second read, by primary key, of a row already in memory.
     */
    private static ActivitySummary ungraded() {
        return new ActivitySummary(WORKOUT, WHEN, SportType.RUNNING.id(), null,
                1800, 5000.0, 360.0, 155, 170, null, null, null, null, "STRAVA", null, null, null, null);
    }

    /** One 5 km run, that many days before the session being graded. A negative number is after it. */
    private static ActivitySummary earlierRun(int daysBefore) {
        return new ActivitySummary(UUID.randomUUID(),
                WHEN.minus(daysBefore, ChronoUnit.DAYS), SportType.RUNNING.id(), null,
                1800, 5000.0, 360.0, 155, 170, null, null, null, null, "STRAVA", null, null, null, null);
    }

    private void givenTheCoachAnswers(String answer) {
        when(coach.askForAdvice(any(), anyString(), anyString(), anyString(), any()))
                .thenReturn(GymCoachReply.answered("<p>" + answer + "</p>"));
    }
}
