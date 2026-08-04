package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.BoxAdvice;
import app.koraei.model.DashboardBox;
import app.koraei.repository.DashboardCommentRepository;
import app.koraei.repository.UserGoalRepository;

/**
 * What the page is allowed to draw out of the store.
 *
 * <p>{@code stored} looked like the method with nothing in it to get wrong — one line, straight
 * through to a query — and it is where a real defect lived for as long as the nutrition card has
 * existed. The verdict on a day's eating is stored per box, not per day, and the query reads every
 * row whatever day it was written on, deliberately: four of the five boxes want exactly that.
 *
 * <p>So last night's verdict came back this morning and was drawn under tiles reading 0 kcal, still
 * quoting yesterday's dinner, with the button offering to update a verdict rather than to close a day
 * that had not started. Nothing in the freshness rules could see it — that machinery decides when to
 * spend a completion, and this box never spends one unasked — so the question "may this be shown"
 * had no answer anywhere.
 *
 * <p>The rule is asserted here rather than only on {@code BoxAdvice} because the filter has to be on
 * the way out of the service: three controllers read through this one method, and a rule applied in
 * two of the three is the version an athlete finds.
 */
class StoredAdviceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 3);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    private DashboardCommentRepository comments;
    private AthleteClock clock;
    private DashboardCommentService service;

    @BeforeEach
    void setUp() {
        comments = mock(DashboardCommentRepository.class);
        clock = mock(AthleteClock.class);
        service = new DashboardCommentService(
                comments,
                mock(OneShotCoach.class),
                mock(DashboardService.class),
                mock(NutritionService.class),
                mock(DailyEnergyService.class),
                mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class),
                mock(UserGoalRepository.class),
                mock(MemoryService.class),
                clock,
                mock(UserService.class),
                mock(TrainingHistoryService.class));
    }

    @Test
    @DisplayName("the verdict on the eating is shown on the day it was asked for")
    void todaysVerdictIsShown() {
        onFile(MONDAY, DashboardBox.NUTRITION);
        when(clock.today(ATHLETE)).thenReturn(MONDAY);

        assertThat(service.stored(ATHLETE)).containsKey(DashboardBox.NUTRITION);
    }

    @Test
    @DisplayName("and is gone the next morning, without being deleted or rewritten")
    void yesterdaysVerdictIsNotShown() {
        onFile(MONDAY, DashboardBox.NUTRITION);
        when(clock.today(ATHLETE)).thenReturn(TUESDAY);

        assertThat(service.stored(ATHLETE))
                .as("the card goes back to offering to close the day, at no cost")
                .doesNotContainKey(DashboardBox.NUTRITION);
    }

    /**
     * The other four are why the query has no date filter in the first place, and they must keep
     * behaving that way. The last session's advice is about the last session until another one
     * lands; the volume chart's covers eight weeks. Dating those would blank half the dashboard
     * every midnight and spend four completions to write back what was already true.
     */
    @Test
    @DisplayName("nothing else is dropped for being written yesterday")
    void theOtherBoxesSurviveTheNight() {
        Map<DashboardBox, BoxAdvice> everyBox = new EnumMap<>(DashboardBox.class);
        for (DashboardBox box : DashboardBox.values()) {
            everyBox.put(box, advice(MONDAY));
        }
        when(comments.advice(ATHLETE)).thenReturn(everyBox);
        when(clock.today(ATHLETE)).thenReturn(TUESDAY);

        assertThat(service.stored(ATHLETE).keySet())
                .containsExactlyInAnyOrder(
                        DashboardBox.LOAD,
                        DashboardBox.VOLUME,
                        DashboardBox.LAST_SESSION,
                        DashboardBox.PLANS);
    }

    /** Each athlete's own day, not the server's: the filter turns over at their midnight. */
    @Test
    @DisplayName("the day that counts is the athlete's own")
    void theAthletesOwnMidnight() {
        onFile(MONDAY, DashboardBox.NUTRITION);
        when(clock.today(ATHLETE)).thenReturn(MONDAY);

        assertThat(service.stored(ATHLETE)).containsKey(DashboardBox.NUTRITION);
        org.mockito.Mockito.verify(clock).today(ATHLETE);
    }

    private void onFile(LocalDate day, DashboardBox box) {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(box, advice(day));
        when(comments.advice(ATHLETE)).thenReturn(stored);
    }

    private static BoxAdvice advice(LocalDate day) {
        return new BoxAdvice("Hai mangiato 250 kcal.", Instant.now(), day, false, 1, "facts");
    }
}
