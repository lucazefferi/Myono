package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.event.ActivityImportedEvent;
import app.myono.event.ActivityRemovedEvent;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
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
                new WorkoutEnergyEstimate(), events, new ManualEffort(new TrainingLoadCalculator()),
                org.mockito.Mockito.mock(NamedSports.class));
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
        YearRecapService yearRecap = mock(YearRecapService.class);
        ImportCacheInvalidator invalidator = new ImportCacheInvalidator(dashboard, charts, yearRecap);

        invalidator.onActivityImported(new ActivityImportedEvent(ATHLETE, ACTIVITY));
        invalidator.onActivityRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        verify(dashboard, times(2)).invalidate(ATHLETE);
        verify(yearRecap, times(2)).forget(ATHLETE);
        // And the charts of the workout that went, which stayed a day in memory (scan S-137).
        verify(charts).forget(ATHLETE, ACTIVITY);
    }

    @Test
    @DisplayName("a planned session closed by the deleted workout is reopened")
    void thePlanIsReopened() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class),
                clock(), mock(DashboardService.class), mock(MemoryService.class));
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.STRENGTH, TODAY, null, null, (short) 60, null, null);
        session.fulfilledBy(ACTIVITY);
        assertThat(session.getStatus()).isEqualTo(PlannedStatus.DONE);

        when(sessions.findByUserIdAndDoneActivityIdIn(ATHLETE, List.of(ACTIVITY))).thenReturn(List.of(session));
        planned.onWorkoutRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        assertThat(session.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(session.getDoneActivityId()).isNull();
    }

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 16);
    private static final java.time.ZoneId ROME = java.time.ZoneId.of("Europe/Rome");

    private static AthleteClock clock() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        return clock;
    }

    /**
     * Luca, 16/10, con «Non hai fatto questo allenamento - Corsa 15/10 4 km» il giorno di un trail di 4 km: la corsa
     * dell'app da 0,24 km aveva chiuso la seduta, il trail letto dagli screen è arrivato con la seduta già chiusa, e
     * cancellata la corsa sbagliata la seduta è tornata da fare con il trail lì accanto. <i>«trail running deve valere
     * come una corsa»</i>.
     */
    @Test
    @DisplayName("cancellata la corsa che chiudeva la seduta, il trail dello stesso giorno la chiude lui")
    void theTrailBesideTheDeletedRunClosesIt() {
        LocalDate yesterday = TODAY.minusDays(1);
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        PlannedSessionService planned = new PlannedSessionService(sessions, activities,
                mock(TrainingPlanService.class), clock(), mock(DashboardService.class), mock(MemoryService.class));
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, yesterday, null, null, (short) 30, null, null);
        run.fulfilledBy(ACTIVITY);
        UUID trailId = UUID.randomUUID();
        java.time.Instant evening = yesterday.atTime(18, 15).atZone(ROME).toInstant();
        // La corsa cancellata può essere ancora nella sessione di Hibernate: non chiude niente.
        Activity deleted = new Activity(ACTIVITY, ATHLETE, evening, SportType.RUNNING.id());
        Activity trail = new Activity(trailId, ATHLETE, evening, SportType.TRAIL.id());
        when(sessions.findByUserIdAndDoneActivityIdIn(ATHLETE, List.of(ACTIVITY))).thenReturn(List.of(run));
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(deleted, trail));
        when(sessions.findByUserIdAndPlannedOnAndSportAndStatus(ATHLETE, yesterday, SportType.RUNNING,
                PlannedStatus.PLANNED)).thenAnswer(asked -> run.getStatus() == PlannedStatus.PLANNED
                        ? List.of(run) : List.of());

        planned.onWorkoutRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        assertThat(run.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(run.getDoneActivityId()).isEqualTo(trailId);
    }

    @Test
    @DisplayName("a session closed by another workout is untouched")
    void otherPlansAreLeftAlone() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class),
                clock(), mock(DashboardService.class), mock(MemoryService.class));
        when(sessions.findByUserIdAndDoneActivityIdIn(eq(ATHLETE), any())).thenReturn(List.of());

        planned.onWorkoutRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        verify(sessions).findByUserIdAndDoneActivityIdIn(ATHLETE, List.of(ACTIVITY));
    }

    @Test
    @DisplayName("deleting an imported activity is announced by the service, not by the page")
    void theOtherPathAnnouncesItselfToo() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/myono/service/ActivityService.java"),
                        StandardCharsets.UTF_8))
                .contains("events.publishEvent(new ActivityRemovedEvent(userId, activityId));");
    }
}
