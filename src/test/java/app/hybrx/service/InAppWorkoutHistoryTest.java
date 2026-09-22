package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.model.Accent;
import app.hybrx.model.Activity;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.model.SportType;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Theme;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.util.IdGenerator;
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
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        when(users.getProfile(athlete)).thenReturn(profileWeighing("80"));

        history = new InAppWorkoutHistory(activities, activityService, users,
                new WorkoutEnergyEstimate(), ids, mock(ApplicationEventPublisher.class));
    }

    private static AthleteProfile profileWeighing(String weightKg) {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                weightKg == null ? null : new BigDecimal(weightKg), new BigDecimal("180"),
                null, SupportedLanguage.ENGLISH, Theme.DARK, Accent.PINK,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, null, false);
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

        ArgumentCaptor<Activity> saved = ArgumentCaptor.forClass(Activity.class);
        verify(activities).save(saved.capture());
        Activity activity = saved.getValue();
        assertThat(activity.getUserId()).isEqualTo(athlete);
        assertThat(activity.getSource()).isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(activity.getSportType()).isEqualTo(SportType.STRENGTH.id());
        assertThat(activity.getTitle()).isEqualTo("Push Day");
        assertThat(activity.getExternalId()).isEqualTo(session.getId().toString());
        assertThat(activity.getStartTime()).isEqualTo(session.getStartedAt());
    }

    @Test
    @DisplayName("no heart rate, no training load - the ratio is not fed a guess")
    void inventsNoTrainingLoad() {
        history.record(athlete, finishedSession());

        ArgumentCaptor<Activity> saved = ArgumentCaptor.forClass(Activity.class);
        verify(activities).save(saved.capture());
        assertThat(saved.getValue().getTrainingLoad()).isNull();
        assertThat(saved.getValue().getAvgHr()).isNull();
    }

    @Test
    @DisplayName("finishing twice records one workout, not two")
    void isIdempotent() {
        WorkoutSession session = finishedSession();
        when(activities.existsByUserIdAndSourceAndExternalId(
                athlete, Activity.SOURCE_IN_APP, session.getId().toString())).thenReturn(true);

        history.record(athlete, session);

        verify(activities, never()).save(any());
    }

    @Test
    @DisplayName("a workout still in progress is not history yet")
    void ignoresAnUnfinishedSession() {
        history.record(athlete, new WorkoutSession(UUID.randomUUID(), athlete, planId, "Push Day"));

        verify(activities, never()).save(any());
    }

    @Test
    @DisplayName("no weight on the profile means no calories, not a made-up number")
    void recordsTheWorkoutWithoutInventingCalories() {
        when(users.getProfile(athlete)).thenReturn(profileWeighing(null));

        history.record(athlete, finishedSession());

        ArgumentCaptor<Activity> saved = ArgumentCaptor.forClass(Activity.class);
        verify(activities).save(saved.capture());
        assertThat(saved.getValue().getCalories()).isNull();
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
