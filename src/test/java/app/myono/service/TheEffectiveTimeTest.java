package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.AthleteProfile;
import app.myono.dto.NewActivity;
import app.myono.exception.NotFoundException;
import app.myono.model.Activity;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.ActivitySourceRepository.StoredSource;
import app.myono.service.ActivityService.TimeCorrection;
import app.myono.util.IdGenerator;

/**
 * Il tempo effettivo: quello che l'atleta scrive quando anche il tempo in movimento è sbagliato.
 *
 * <p>Il timer non fermato, la pausa automatica spenta: il tempo in movimento di Garmin è 36 minuti per
 * una ripetuta da 29. Decisioni di Davide, 25/09: si scrive dalla pagina dell'attività e parte dal
 * tempo in movimento; cambia SOLO passo e carico - le calorie restano quelle che erano; lo stesso
 * tempo di Garmin lascia il passo identico. Controllato dal server: più di zero e non oltre il
 * trascorso, e l'attività si trova per id e per atleta.
 */
class TheEffectiveTimeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID ANOTHER = UUID.randomUUID();
    private static final int ELAPSED = 2183;
    private static final int MOVING = 1739;

    private final TrainingLoadCalculator calculator = new TrainingLoadCalculator();
    private ActivityRepository activities;
    private ActivitySourceRepository sources;
    private ActivityService service;
    private Activity run;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        sources = mock(ActivitySourceRepository.class);
        UserService users = mock(UserService.class);
        AthleteProfile profile = mock(AthleteProfile.class);
        when(profile.effectiveMaxHr()).thenReturn(190);
        when(users.getProfile(ATHLETE)).thenReturn(profile);
        @SuppressWarnings("unchecked")
        ObjectProvider<UserService> theUsers = mock(ObjectProvider.class);
        when(theUsers.getObject()).thenReturn(users);
        service = new ActivityService(activities, sources, mock(IdGenerator.class),
                mock(DuplicateWorkoutMerge.class), mock(ApplicationEventPublisher.class),
                mock(app.myono.repository.WorkoutSessionRepository.class), calculator, theUsers,
                mock(app.myono.repository.ActivityLapRepository.class));

        run = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-09-25T06:00:00Z"), "RUNNING");
        run.setSource("STRAVA");
        run.setExternalId("123");
        run.setDistanceMeters(new BigDecimal("6000.0"));
        run.setDurationSeconds(ELAPSED);
        run.setMovingTimeSeconds(MOVING);
        run.setAvgPaceSecondsPerKm(new BigDecimal("289.8"));
        run.setAvgHr((short) 160);
        run.setMaxHr((short) 182);
        run.setCalories(450);
        run.setTrainingLoad(BigDecimal.valueOf(calculator.calculate(MOVING, 160, 190, null))
                .setScale(1, java.math.RoundingMode.HALF_UP));
        when(activities.findByIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.of(run));
        when(activities.findByIdAndUserId(run.getId(), ANOTHER)).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("a effective time changes the pace and the load, and not the calories")
    void itChangesPaceAndLoadOnly() {
        assertThat(service.setEffectiveTime(ATHLETE, run.getId(), 1500)).isEqualTo(TimeCorrection.SAVED);

        assertThat(run.getEffectiveTimeSeconds()).isEqualTo(1500);
        assertThat(run.getWorkSeconds()).isEqualTo(1500);
        assertThat(run.getAvgPaceSecondsPerKm()).isEqualByComparingTo("250.0");
        assertThat(run.getTrainingLoad().doubleValue())
                .isCloseTo(calculator.calculate(1500, 160, 190, null), org.assertj.core.data.Offset.offset(0.05));
        assertThat(run.getCalories()).isEqualTo(450);
        assertThat(run.getMovingTimeSeconds()).as("the provider's own figure stays").isEqualTo(MOVING);
        verify(activities).save(run);
    }

    @Test
    @DisplayName("writing Garmin's own time leaves the pace identical, and nothing is stored")
    void theSameTimeAsGarminChangesNothing() {
        BigDecimal pace = run.getAvgPaceSecondsPerKm();
        BigDecimal load = run.getTrainingLoad();

        assertThat(service.setEffectiveTime(ATHLETE, run.getId(), MOVING)).isEqualTo(TimeCorrection.CLEARED);

        assertThat(run.getEffectiveTimeSeconds()).isNull();
        assertThat(run.getAvgPaceSecondsPerKm()).isEqualByComparingTo(pace);
        assertThat(run.getTrainingLoad()).isEqualByComparingTo(load);
    }

    @Test
    @DisplayName("emptying the field goes back to the provider's pace and load")
    void emptyingGoesBackToTheProvider() {
        service.setEffectiveTime(ATHLETE, run.getId(), 1500);
        when(sources.findForActivity(ATHLETE, run.getId())).thenReturn(List.of(new StoredSource(
                new NewActivity(run.getStartTime(), "RUNNING", ELAPSED, MOVING, 6000.0, 160, 182, 289.8,
                        null, null, null, null, 450, 41.3, "123", "STRAVA"), null)));

        assertThat(service.setEffectiveTime(ATHLETE, run.getId(), null)).isEqualTo(TimeCorrection.CLEARED);

        assertThat(run.getEffectiveTimeSeconds()).isNull();
        assertThat(run.getAvgPaceSecondsPerKm()).isEqualByComparingTo("289.8");
        assertThat(run.getTrainingLoad()).isEqualByComparingTo("41.3");
    }

    @Test
    @DisplayName("zero, a negative time or more than the elapsed one are refused, and nothing changes")
    void outOfRangeIsRefused() {
        assertThat(service.setEffectiveTime(ATHLETE, run.getId(), 0)).isEqualTo(TimeCorrection.OUT_OF_RANGE);
        assertThat(service.setEffectiveTime(ATHLETE, run.getId(), -60)).isEqualTo(TimeCorrection.OUT_OF_RANGE);
        assertThat(service.setEffectiveTime(ATHLETE, run.getId(), ELAPSED + 1)).isEqualTo(TimeCorrection.OUT_OF_RANGE);
        verify(activities, never()).save(any(Activity.class));
        assertThat(run.getEffectiveTimeSeconds()).isNull();

        assertThat(service.setEffectiveTime(ATHLETE, run.getId(), ELAPSED))
                .as("the elapsed time itself is the ceiling, and allowed")
                .isEqualTo(TimeCorrection.SAVED);
    }

    @Test
    @DisplayName("somebody else's activity is not found")
    void anotherAthletesActivityIsNotFound() {
        assertThatThrownBy(() -> service.setEffectiveTime(ANOTHER, run.getId(), 1500))
                .isInstanceOf(NotFoundException.class);
        assertThat(run.getEffectiveTimeSeconds()).isNull();
    }

    /**
     * Rebuilding the workout from the sources that remain - a provider disconnected, one recording
     * deleted - rewrites pace and load from them. The effective time is the athlete's, and wins.
     */
    @Test
    @DisplayName("a rebuild from the remaining sources keeps the effective time's pace and load")
    void aRebuildKeepsTheCorrection() {
        service.setEffectiveTime(ATHLETE, run.getId(), 1500);
        when(sources.deleteOne(ATHLETE, "HEALTH_CONNECT", "hc-1")).thenReturn(Optional.of(run.getId()));
        when(sources.findForActivity(ATHLETE, run.getId())).thenReturn(List.of(new StoredSource(
                new NewActivity(run.getStartTime(), "RUNNING", ELAPSED, MOVING, 6000.0, 160, 182, 289.8,
                        null, null, null, null, 450, 41.3, "123", "STRAVA"), null)));

        service.deleteFromSource(ATHLETE, "HEALTH_CONNECT", "hc-1");

        assertThat(run.getEffectiveTimeSeconds()).isEqualTo(1500);
        assertThat(run.getAvgPaceSecondsPerKm()).isEqualByComparingTo("250.0");
        assertThat(run.getCalories()).isEqualTo(450);
    }
}
