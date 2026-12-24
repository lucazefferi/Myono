package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteProfile;
import app.myono.dto.NewActivity;
import app.myono.model.Accent;
import app.myono.model.Activity;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.model.WorkoutSession;
import app.myono.repository.ActivityRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** A workout done in the application has to reach the same history as one done on a watch. */
class InAppWorkoutHistoryTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    private ActivityRepository activities;
    private ActivityService activityService;
    private UserService users;
    private InAppWorkoutHistory history;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        activityService = mock(ActivityService.class);
        users = mock(UserService.class);
        when(users.getProfile(athlete)).thenReturn(profileWeighing("80"));
        when(activityService.createWithResult(any(), any(), any()))
                .thenReturn(new ActivityService.WriteResult(UUID.randomUUID(),
                        ActivityService.WriteDisposition.CREATED));

        history = new InAppWorkoutHistory(activities, activityService, users,
                new WorkoutEnergyEstimate(), mock(ApplicationEventPublisher.class),
                new ManualEffort(new TrainingLoadCalculator()), org.mockito.Mockito.mock(NamedSports.class));
    }

    private static AthleteProfile profileWeighing(String weightKg) {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                weightKg == null ? null : new BigDecimal(weightKg), new BigDecimal("180"),
                null, SupportedLanguage.ENGLISH, Theme.DARK, Accent.ATOMIC,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, null, false, app.myono.model.LookStyle.BENTO, false);
    }

    private WorkoutSession finishedSession() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, planId, "Push Day");
        session.finish();
        return session;
    }

    @Test
    @DisplayName("finishing a workout puts it in the activity history, named and with its sport")
    void recordsTheWorkout() {
        WorkoutSession session = finishedSession();

        history.record(athlete, session);

        ArgumentCaptor<NewActivity> saved = ArgumentCaptor.forClass(NewActivity.class);
        verify(activityService).createWithResult(eq(athlete), saved.capture(), eq("Push Day"));
        NewActivity activity = saved.getValue();
        assertThat(activity.source()).isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(activity.sportType()).isEqualTo(SportType.STRENGTH.id());
        assertThat(activity.externalId()).isEqualTo(session.getId().toString());
        assertThat(activity.startTime()).isEqualTo(session.getStartedAt());
    }

    @Test
    @DisplayName("no heart rate, no training load - the ratio is not fed a guess")
    void inventsNoTrainingLoad() {
        history.record(athlete, finishedSession());

        ArgumentCaptor<NewActivity> saved = ArgumentCaptor.forClass(NewActivity.class);
        verify(activityService).createWithResult(any(), saved.capture(), any());
        assertThat(saved.getValue().trainingLoad()).isNull();
        assertThat(saved.getValue().avgHeartRate()).isNull();
    }

    @Test
    @DisplayName("finishing twice records one workout, not two")
    void isIdempotent() {
        WorkoutSession session = finishedSession();
        when(activities.existsByUserIdAndSourceAndExternalId(
                athlete, Activity.SOURCE_IN_APP, session.getId().toString())).thenReturn(true);

        history.record(athlete, session);

        verify(activityService, never()).createWithResult(any(), any(), any());
    }

    @Test
    @DisplayName("a workout still in progress is not history yet")
    void ignoresAnUnfinishedSession() {
        history.record(athlete, new WorkoutSession(UUID.randomUUID(), athlete, planId, "Push Day"));

        verify(activityService, never()).createWithResult(any(), any(), any());
    }

    @Test
    @DisplayName("no weight on the profile means no calories, not a made-up number")
    void recordsTheWorkoutWithoutInventingCalories() {
        when(users.getProfile(athlete)).thenReturn(profileWeighing(null));

        history.record(athlete, finishedSession());

        ArgumentCaptor<NewActivity> saved = ArgumentCaptor.forClass(NewActivity.class);
        verify(activityService).createWithResult(any(), saved.capture(), any());
        assertThat(saved.getValue().calories()).isNull();
    }

    @Test
    @DisplayName("deleting a session removes only its provider observation")
    void forgetsTheCompanionSource() {
        UUID sessionId = UUID.randomUUID();
        when(activityService.deleteFromSource(
                athlete, Activity.SOURCE_IN_APP, sessionId.toString())).thenReturn(true);

        history.forget(athlete, sessionId);

        verify(activityService).deleteFromSource(
                athlete, Activity.SOURCE_IN_APP, sessionId.toString());
        verify(activities, never()).deleteByUserIdAndSourceAndExternalId(any(), any(), any());
    }

    @Test
    @DisplayName("moving a session moves its source through the canonical lifecycle")
    void movesTheCompanionSource() {
        WorkoutSession session = finishedSession();

        history.moveTo(athlete, session);

        verify(activityService).moveFromSource(athlete, Activity.SOURCE_IN_APP,
                session.getId().toString(), session.getStartedAt());
    }
}
