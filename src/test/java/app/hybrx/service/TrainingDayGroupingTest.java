package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.TrainingDay;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * The last-session card groups by the day trained, and the day is the athlete's own.
 *
 * <p>This has been reported twice from the same screenshot. The card drew the newest workout of all,
 * which is half an answer for somebody who lifts and runs; then it drew the newest workout in each
 * sport, which is not an answer at all — <i>"deve mostrare solo l'ultima giornata di allenamento e ad
 * espansione la penultima"</i>. A day is the unit training is remembered in.
 *
 * <p>Two things here are easy to get wrong and invisible when they are. A Wednesday of weights and a
 * walk has to arrive as one day holding two workouts, not as two answers; and which day a workout
 * falls on is a question about the athlete's time zone, not the server's — a session at half past
 * midnight in Rome is a Tuesday to them and a Monday in UTC.
 */
class TrainingDayGroupingTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private final ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);

    private LastSessionsService serviceReading(ActivitySummary... rows) {
        when(clock.zoneOf(eq(ATHLETE))).thenReturn(ROME);
        when(activities.since(eq(ATHLETE), any(Instant.class), anyInt())).thenReturn(List.of(rows));

        WorkoutEffectivenessService grades = mock(WorkoutEffectivenessService.class);
        UserService users = mock(UserService.class);
        // No profile means no maximum heart rate, which means no zone. The service is written to
        // survive that, and this test is not about zones.
        when(users.getProfile(any())).thenThrow(new IllegalStateException("no profile"));
        return new LastSessionsService(activities, mock(WorkoutSessionRepository.class), grades,
                mock(HeartRateZoneCalculator.class), users, clock);
    }

    /** A workout at a wall-clock time in Rome, which is what the athlete would call it. */
    private static ActivitySummary at(String localDateTime, String sport) {
        Instant when = LocalDateTime.parse(localDateTime).atZone(ROME).toInstant();
        return new ActivitySummary(UUID.randomUUID(), when, sport, null, 3600, 10_000.0,
                null, null, null, null, null, null, null, "STRAVA", null, null, null, null);
    }

    /**
     * Davide's own screenshot: a run on the Saturday, weights and a walk on the Tuesday before.
     *
     * <p>The Tuesday is one day with two workouts in it. Under the old grouping it was two blocks
     * with two headings, which read as two separate answers to the same question.
     */
    @Test
    @DisplayName("a day of two workouts is one day, not two answers")
    void aDayHoldsEverythingDoneOnIt() {
        List<TrainingDay> days = serviceReading(
                at("2026-08-15T20:14", "RUNNING"),
                at("2026-08-11T14:28", "WALKING"),
                at("2026-08-11T13:47", "STRENGTH")).forAthlete(ATHLETE);

        assertThat(days).hasSize(2);
        assertThat(days.get(0).day()).isEqualTo(LocalDate.of(2026, 8, 15));
        assertThat(days.get(0).count()).isEqualTo(1);
        assertThat(days.get(1).day()).isEqualTo(LocalDate.of(2026, 8, 11));
        assertThat(days.get(1).count())
                .as("the walk and the weights are the same Tuesday")
                .isEqualTo(2);
        assertThat(days.get(1).sessions())
                .extracting(card -> card.activity().sportType())
                .as("newest first inside the day, as the query returned them")
                .containsExactly("WALKING", "STRENGTH");
    }

    /**
     * Two days and no more, however much is behind them.
     *
     * <p>The card is "what did I just do". The rest of the history is /sessions, one tap below it,
     * and a card that keeps growing is the history page drawn twice.
     */
    @Test
    @DisplayName("only the last day and the one before it are drawn")
    void theThirdDayIsNotOnTheCard() {
        List<TrainingDay> days = serviceReading(
                at("2026-08-15T18:00", "RUNNING"),
                at("2026-08-14T18:00", "STRENGTH"),
                at("2026-08-13T18:00", "CYCLING"),
                at("2026-08-12T18:00", "RUNNING")).forAthlete(ATHLETE);

        assertThat(days).hasSize(2);
        assertThat(days).extracting(TrainingDay::day)
                .containsExactly(LocalDate.of(2026, 8, 15), LocalDate.of(2026, 8, 14));
    }

    /**
     * The day is the athlete's, not the server's.
     *
     * <p>00:30 in Rome is 22:30 the previous day in UTC. Grouped on the wrong one, a late Tuesday
     * session and a Tuesday-morning session land on different days and the card shows a Tuesday cut
     * in half — which is exactly the kind of fault that never reproduces on a machine set to UTC.
     */
    @Test
    @DisplayName("a session after midnight belongs to the day the athlete says it does")
    void theDayIsTheAthletesOwn() {
        List<TrainingDay> days = serviceReading(
                at("2026-08-11T00:30", "RUNNING"),
                at("2026-08-10T19:00", "STRENGTH")).forAthlete(ATHLETE);

        assertThat(days.get(0).day())
                .as("half past midnight in Rome is the 11th, and 22:30 UTC on the 10th")
                .isEqualTo(LocalDate.of(2026, 8, 11));
        assertThat(days.get(1).day()).isEqualTo(LocalDate.of(2026, 8, 10));
    }

    @Test
    @DisplayName("an athlete who has not trained lately gets no card at all")
    void nothingTrainedMeansNoDays() {
        assertThat(serviceReading().forAthlete(ATHLETE)).isEmpty();
    }
}
