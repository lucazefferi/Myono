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
import app.hybrx.util.IdGenerator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/**
 * A deleted workout stops being counted.
 *
 * <p>Reported from production, with a photograph: a gym workout logged for a test took the week to
 * 2 / 2, and after deleting it the tile still read 2 / 2. The row was gone from the database the whole
 * time. What was left was the cached dashboard summary — and nothing had told it, because adding a
 * workout published an event and removing one published nothing. The two halves of the same story
 * disagreed for the fifteen minutes the cache lives.
 *
 * <p>The fix is one rule, stated in one place: <b>whoever removes a workout announces it</b>. Both
 * deletion paths now do — the gym session's companion row and an imported activity — and the two
 * things built on that history listen: the dashboard cache, and the planned session that the workout
 * had ticked off.
 *
 * <p>Its own event rather than a reuse of the import one, and that is not tidiness: the fulfilment
 * listener reacts to imports by marking a planned session done, so announcing a deletion as an import
 * would tick a plan off because a workout was deleted.
 */
class DeletedWorkoutTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();

    private ActivityRepository activities;
    private ApplicationEventPublisher events;
    private InAppWorkoutHistory history;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        events = mock(ApplicationEventPublisher.class);
        history = new InAppWorkoutHistory(activities, mock(UserService.class),
                new WorkoutEnergyEstimate(), mock(IdGenerator.class), events);
    }

    private Activity companion() {
        Activity activity = new Activity(ACTIVITY, ATHLETE, Instant.now(), SportType.STRENGTH.id());
        activity.setSource(Activity.SOURCE_IN_APP);
        activity.setExternalId(SESSION.toString());
        return activity;
    }

    /** The report, in one test: the row goes, and something says so. */
    @Test
    @DisplayName("deleting a gym workout removes its history row and announces it")
    void deletingAWorkoutIsAnnounced() {
        when(activities.findByUserIdAndSourceAndExternalId(ATHLETE, Activity.SOURCE_IN_APP, SESSION.toString()))
                .thenReturn(Optional.of(companion()));

        history.forget(ATHLETE, SESSION);

        verify(activities).deleteByUserIdAndSourceAndExternalId(
                ATHLETE, Activity.SOURCE_IN_APP, SESSION.toString());

        ArgumentCaptor<ActivityRemovedEvent> announced =
                ArgumentCaptor.forClass(ActivityRemovedEvent.class);
        verify(events).publishEvent(announced.capture());
        assertThat(announced.getValue().userId()).isEqualTo(ATHLETE);
        assertThat(announced.getValue().activityId())
                .as("the workout that went, so a listener can tell whether it was one of theirs")
                .isEqualTo(ACTIVITY);
    }

    /**
     * And it must not be announced as an import.
     *
     * <p>{@code PlannedSessionService} closes a planned session when it hears an import. An
     * {@code ActivityImportedEvent} published on a deletion would mark a plan done because a workout
     * was deleted — the same defect as the one being fixed, pointing the other way.
     */
    @Test
    @DisplayName("a deletion is never announced as an import")
    void aDeletionIsNotAnImport() {
        when(activities.findByUserIdAndSourceAndExternalId(any(), any(), any()))
                .thenReturn(Optional.of(companion()));

        history.forget(ATHLETE, SESSION);

        verify(events, never()).publishEvent(any(ActivityImportedEvent.class));
    }

    /**
     * Nothing to remove, nothing to say.
     *
     * <p>A session the athlete never finished has no companion row. An event for it would evict a
     * cache that was still correct — cheap, but it is the sort of noise that makes "the cache is
     * cleared whenever it needs to be" untestable.
     */
    @Test
    @DisplayName("deleting an unfinished session announces nothing")
    void nothingRemovedNothingAnnounced() {
        when(activities.findByUserIdAndSourceAndExternalId(any(), any(), any()))
                .thenReturn(Optional.empty());

        history.forget(ATHLETE, SESSION);

        verify(activities, never()).deleteByUserIdAndSourceAndExternalId(any(), any(), any());
        verify(events, never()).publishEvent(any());
    }

    /** The dashboard listens in both directions. It used to hear only one. */
    @Test
    @DisplayName("the cache is cleared when a workout is removed, as it is when one arrives")
    void theCacheHearsBothDirections() {
        DashboardService dashboard = mock(DashboardService.class);
        ImportCacheInvalidator invalidator = new ImportCacheInvalidator(dashboard);

        invalidator.onActivityImported(new ActivityImportedEvent(ATHLETE, ACTIVITY));
        invalidator.onActivityRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        verify(dashboard, times(2)).invalidate(ATHLETE);
    }

    /**
     * The plan the deleted workout had ticked off goes back to open.
     *
     * <p>"Done" against a workout that no longer exists is the reported defect one screen over: the
     * agenda would go on saying the session was done, and "what is left this week" is built from
     * exactly that. Back to PLANNED rather than SKIPPED, because deleting a record of training says
     * nothing about whether the athlete still intends to do it.
     */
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

        when(sessions.findByUserIdAndDoneActivityId(ATHLETE, ACTIVITY)).thenReturn(List.of(session));
        planned.onWorkoutRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        assertThat(session.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(session.getDoneActivityId()).isNull();
    }

    /** And only that one: a session closed by a different workout is left alone. */
    @Test
    @DisplayName("a session closed by another workout is untouched")
    void otherPlansAreLeftAlone() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class),
                mock(AthleteClock.class), mock(DashboardService.class), mock(MemoryService.class));

        when(sessions.findByUserIdAndDoneActivityId(eq(ATHLETE), any())).thenReturn(List.of());
        planned.onWorkoutRemoved(new ActivityRemovedEvent(ATHLETE, ACTIVITY));

        verify(sessions).findByUserIdAndDoneActivityId(ATHLETE, ACTIVITY);
    }

    /**
     * The other delete path announces itself too, from the service rather than the controller.
     *
     * <p>Deleting an imported activity worked, and worked only because {@code ActivityController}
     * remembered to clear the cache afterwards. The gym-session path had no such line and shipped this
     * bug. One rule - whoever deletes announces - is what makes forgetting it impossible rather than
     * merely unlikely.
     */
    @Test
    @DisplayName("deleting an imported activity is announced by the service, not by the page")
    void theOtherPathAnnouncesItselfToo() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/hybrx/service/ActivityService.java"),
                        StandardCharsets.UTF_8))
                .contains("events.publishEvent(new ActivityRemovedEvent(userId, activityId));");
    }
}
