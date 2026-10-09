package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.event.ActivityRemovedEvent;
import app.hybrx.model.Activity;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** A deleted workout stops being counted without erasing another provider's observation. */
class DeletedWorkoutTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();

    private ActivityRepository activities;
    private ActivityService activityService;
    private ApplicationEventPublisher events;
    private InAppWorkoutHistory history;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        activityService = mock(ActivityService.class);
        events = mock(ApplicationEventPublisher.class);
        history = new InAppWorkoutHistory(activities, activityService, mock(UserService.class),
                new WorkoutEnergyEstimate(), events, new ManualEffort(new TrainingLoadCalculator()));
    }

    @Test
    @DisplayName("deleting a gym workout delegates to the multi-source lifecycle")
    void deletingAWorkoutUsesItsSourceIdentity() {
        when(activityService.deleteFromSource(
                ATHLETE, Activity.SOURCE_IN_APP, SESSION.toString())).thenReturn(true);

        history.forget(ATHLETE, SESSION);

        verify(activityService).deleteFromSource(
                ATHLETE, Activity.SOURCE_IN_APP, SESSION.toString());
        verify(activities, never()).deleteByUserIdAndSourceAndExternalId(any(), any(), any());
    }

    @Test
    @DisplayName("the history adapter does not mislabel a deletion as an import")
    void aDeletionIsNotAnImport() {
        when(activityService.deleteFromSource(any(), any(), any())).thenReturn(true);

        history.forget(ATHLETE, SESSION);

        verify(events, never()).publishEvent(any(ActivityImportedEvent.class));
    }

    @Test
    @DisplayName("a missing companion produces no local event")
    void nothingRemovedNothingAnnounced() {
        when(activityService.deleteFromSource(any(), any(), any())).thenReturn(false);

        history.forget(ATHLETE, SESSION);

        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("the cache is cleared when a workout is removed, as it is when one arrives")
    void theCacheHearsBothDirections() {
        DashboardService dashboard = mock(DashboardService.class);
        TelemetryQueryService charts = mock(TelemetryQueryService.class);
        ImportCacheInvalidator invalidator = new ImportCacheInvalidator(dashboard, charts);

        invalidator.onActivityImported(new ActivityImportedEvent(ATHLETE, ACTIVITY));
        invalidator.onActivityRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        verify(dashboard, times(2)).invalidate(ATHLETE);
        // And the charts of the workout that went, which stayed a day in memory (scan S-137).
        verify(charts).forget(ATHLETE, ACTIVITY);
    }

    @Test
    @DisplayName("a planned session closed by the deleted workout is reopened")
    void thePlanIsReopened() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class),
                mock(AthleteClock.class), mock(DashboardService.class), mock(MemoryService.class));
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.STRENGTH, LocalDate.now(), null, null, (short) 60, null, null);
        session.fulfilledBy(ACTIVITY);
        assertThat(session.getStatus()).isEqualTo(PlannedStatus.DONE);

        when(sessions.findByUserIdAndDoneActivityIdIn(ATHLETE, List.of(ACTIVITY))).thenReturn(List.of(session));
        planned.onWorkoutRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        assertThat(session.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(session.getDoneActivityId()).isNull();
    }

    @Test
    @DisplayName("a session closed by another workout is untouched")
    void otherPlansAreLeftAlone() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class),
                mock(AthleteClock.class), mock(DashboardService.class), mock(MemoryService.class));
        when(sessions.findByUserIdAndDoneActivityIdIn(eq(ATHLETE), any())).thenReturn(List.of());

        planned.onWorkoutRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        verify(sessions).findByUserIdAndDoneActivityIdIn(ATHLETE, List.of(ACTIVITY));
    }

    @Test
    @DisplayName("deleting an imported activity is announced by the service, not by the page")
    void theOtherPathAnnouncesItselfToo() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/hybrx/service/ActivityService.java"),
                        StandardCharsets.UTF_8))
                .contains("events.publishEvent(new ActivityRemovedEvent(userId, activityId));");
    }
}
