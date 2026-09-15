package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.HealthWorkoutUpload;
import app.hybrx.dto.HealthWorkoutWindow;
import app.hybrx.dto.NewActivity;
import app.hybrx.model.Accent;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Theme;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class HealthWorkoutServiceTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-15T12:00:00Z");
    private ActivityService activities;
    private TrainingLoadCalculator load;
    private HealthWorkoutService service;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityService.class);
        load = mock(TrainingLoadCalculator.class);
        UserService users = mock(UserService.class);
        when(users.getProfile(USER)).thenReturn(profile());
        when(load.calculate(any(), any(), any(), any())).thenReturn(42.0);
        when(activities.create(eq(USER), any(NewActivity.class), any(), any(), any()))
                .thenReturn(ACTIVITY);
        service = new HealthWorkoutService(
                activities, load, users, mock(ApplicationEventPublisher.class));
    }

    @Test
    void mapsTheStravaEquivalentSummaryAndNormalizesRunningCadence() {
        var upload = upload(List.of(workout("apple-1", NOW.minusSeconds(3600), NOW)));

        assertThat(service.save(USER, upload, window())).isEqualTo(1);

        var captured = ArgumentCaptor.forClass(NewActivity.class);
        verify(activities).create(eq(USER), captured.capture(), eq("Morning Run"),
                eq("com.apple.health"), eq(NOW));
        NewActivity activity = captured.getValue();
        assertThat(activity.sportType()).isEqualTo("RUNNING");
        assertThat(activity.durationSeconds()).isEqualTo(3600);
        assertThat(activity.movingTimeSeconds()).isEqualTo(3500);
        assertThat(activity.distanceMeters()).isEqualTo(10_000d);
        assertThat(activity.avgPaceSecondsPerKm()).isEqualTo(350d);
        assertThat(activity.avgCadence()).isEqualTo(88);
        assertThat(activity.avgPowerWatts()).isEqualTo(245);
        assertThat(activity.maxPowerWatts()).isEqualTo(510);
        assertThat(activity.trainingLoad()).isEqualTo(42d);
        assertThat(activity.source()).isEqualTo("HEALTHKIT");
    }

    @Test
    void rejectsDuplicatesOutsideWindowsAndContradictoryMovingTime() {
        var first = workout("same", NOW.minusSeconds(3600), NOW);
        assertThatThrownBy(() -> service.save(USER, upload(List.of(first, first)), window()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.save(USER,
                upload(List.of(workout("old", NOW.minusSeconds(31 * 86400L), NOW))), window()))
                .isInstanceOf(IllegalArgumentException.class);
        var impossible = new HealthWorkoutUpload.Workout("bad", null, null,
                NOW.minusSeconds(60), NOW, "RUNNING", 61, null, null, null,
                null, null, null, null, null, null);
        assertThatThrownBy(() -> service.save(USER, upload(List.of(impossible)), window()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deletionAcceptsOnlyNativeHealthProviders() {
        assertThatThrownBy(() -> service.delete(USER, "STRAVA"))
                .isInstanceOf(IllegalArgumentException.class);
        service.delete(USER, "HEALTH_CONNECT");
        verify(activities).deleteAllFromSource(USER, "HEALTH_CONNECT");
    }

    private HealthWorkoutUpload upload(List<HealthWorkoutUpload.Workout> workouts) {
        return new HealthWorkoutUpload("ticket", "HEALTHKIT", workouts);
    }

    private HealthWorkoutWindow window() {
        return new HealthWorkoutWindow(NOW.minusSeconds(30 * 86400L), NOW);
    }

    private HealthWorkoutUpload.Workout workout(String id, Instant start, Instant end) {
        return new HealthWorkoutUpload.Workout(id, "Morning Run", "com.apple.health",
                start, end, "RUNNING", 3500, 10_000d, 145, 171,
                245, 510, 176d, 52d, 620, NOW);
    }

    private AthleteProfile profile() {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                new BigDecimal("80"), new BigDecimal("180"), (short) 190,
                SupportedLanguage.ENGLISH, Theme.DARK, Accent.PINK,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, false);
    }
}
