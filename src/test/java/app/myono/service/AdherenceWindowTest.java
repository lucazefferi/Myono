package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.PlannedSessionService.Adherence;

/**
 * What the coach is allowed to count as a missed session.
 *
 * <p>Behind the reported complaint, in his words: <i>"ho corso domenica e correrò oggi come previsto
 * da programma, non dovrebbe rilevare che salto la corsa"</i>. Two separate ways an application gets
 * this wrong, and both are closed here.
 *
 * <p>The first is counting a day that is not over. A session planned for this evening has not been
 * missed at six o'clock, and any job that reads the current week will sooner or later say it has.
 * The window ends last Sunday, so the day the athlete is standing in cannot be counted at all.
 *
 * <p>The second is counting a session nobody ticked. Nothing in this application is marked off by
 * hand — a workout on the day, in the discipline, closes the session — so a Sunday run that arrived
 * from a watch without the status column being flipped is still a Sunday run.
 */
class AdherenceWindowTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    /** A Wednesday, so "this week" and "the last whole weeks" are plainly different things. */
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 19);
    private static final LocalDate LAST_SUNDAY = LocalDate.of(2026, 8, 16);

    private final UUID athlete = UUID.randomUUID();

    private PlannedSessionRepository sessions;
    private ActivityRepository activities;
    private PlannedSessionService service;

    @BeforeEach
    void setUp() {
        sessions = mock(PlannedSessionRepository.class);
        activities = mock(ActivityRepository.class);

        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(TODAY);
        when(clock.zoneOf(athlete)).thenReturn(ROME);

        service = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class),
                clock, mock(DashboardService.class), mock(MemoryService.class));
        noWorkouts();
    }

    /**
     * The window is whole finished weeks, ending last Sunday.
     *
     * <p>This is the guarantee rather than a behaviour: today is outside the range that reaches the
     * database, so no amount of later arithmetic can call today's run missed.
     */
    @Test
    @DisplayName("the current week is never read, so today cannot be counted as missed")
    void theWindowStopsAtLastSunday() {
        when(sessions.between(eq(athlete), any(), any())).thenReturn(List.of());

        service.adherence(athlete, 4);

        ArgumentCaptor<LocalDate> from = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> to = ArgumentCaptor.forClass(LocalDate.class);
        org.mockito.Mockito.verify(sessions).between(eq(athlete), from.capture(), to.capture());

        assertThat(to.getValue()).isEqualTo(LAST_SUNDAY);
        assertThat(from.getValue())
                .as("four whole weeks back from there, starting on a Monday")
                .isEqualTo(LocalDate.of(2026, 7, 20));
        assertThat(to.getValue()).isBefore(TODAY);
    }

    /**
     * A run that happened closes the session, ticked or not.
     *
     * <p>The reported Sunday. The session is still {@code PLANNED} in the table because nobody
     * presses anything in this application; the workout is what says it happened.
     */
    @Test
    @DisplayName("a workout on the day in the discipline counts, even with the session still open")
    void anUntickedWorkoutStillCounts() {
        when(sessions.between(eq(athlete), any(), any())).thenReturn(List.of(
                planned(LAST_SUNDAY, SportType.RUNNING, PlannedStatus.PLANNED)));
        workouts(activity(LAST_SUNDAY, "RUNNING"));

        assertThat(service.adherence(athlete, 4))
                .containsExactly(Map.entry(SportType.RUNNING, new Adherence(1, 0)));
    }

    /** And a workout in another discipline does not close a run. */
    @Test
    @DisplayName("a gym session on the day does not tick off the run planned for it")
    void theDisciplineHasToMatch() {
        when(sessions.between(eq(athlete), any(), any())).thenReturn(List.of(
                planned(LAST_SUNDAY, SportType.RUNNING, PlannedStatus.PLANNED)));
        workouts(activity(LAST_SUNDAY, "STRENGTH"));

        assertThat(service.adherence(athlete, 4))
                .containsExactly(Map.entry(SportType.RUNNING, new Adherence(1, 1)));
    }

    /**
     * One workout closes one session.
     *
     * <p>Two runs booked on the same day and one run done is one done and one missed. Without the
     * workout being consumed, the single run would answer for both and the athlete would be recorded
     * as having kept a plan they half kept.
     */
    @Test
    @DisplayName("one run cannot close two sessions on the same day")
    void aWorkoutIsClaimedOnce() {
        when(sessions.between(eq(athlete), any(), any())).thenReturn(List.of(
                planned(LAST_SUNDAY, SportType.RUNNING, PlannedStatus.PLANNED),
                planned(LAST_SUNDAY, SportType.RUNNING, PlannedStatus.PLANNED)));
        workouts(activity(LAST_SUNDAY, "RUNNING"));

        assertThat(service.adherence(athlete, 4))
                .containsExactly(Map.entry(SportType.RUNNING, new Adherence(2, 1)));
    }

    /** Each discipline is counted against its own plan, never pooled. */
    @Test
    @DisplayName("running and lifting are counted separately")
    void disciplinesAreCountedApart() {
        when(sessions.between(eq(athlete), any(), any())).thenReturn(List.of(
                planned(LAST_SUNDAY, SportType.RUNNING, PlannedStatus.DONE),
                planned(LAST_SUNDAY.minusDays(1), SportType.STRENGTH, PlannedStatus.SKIPPED)));

        assertThat(service.adherence(athlete, 4)).isEqualTo(Map.of(
                SportType.RUNNING, new Adherence(1, 0),
                SportType.STRENGTH, new Adherence(1, 1)));
    }

    /** Nothing planned is not a habit of any kind, and produces no entry to reason about. */
    @Test
    @DisplayName("an athlete who booked nothing has no record to read")
    void nothingPlannedIsNothingToSay() {
        when(sessions.between(eq(athlete), any(), any())).thenReturn(List.of());

        assertThat(service.adherence(athlete, 4)).isEmpty();
    }

    // ---------- fixtures ----------

    /** Built the way the application builds one: a tenant, then a description, then its fate. */
    private PlannedSession planned(LocalDate day, SportType sport, PlannedStatus status) {
        PlannedSession session = new PlannedSession(athlete);
        session.describe(sport, day, null, null, null, null, null);
        if (status == PlannedStatus.DONE) {
            session.fulfilledBy(UUID.randomUUID());
        } else if (status == PlannedStatus.SKIPPED) {
            session.skip();
        }
        return session;
    }

    private static Activity activity(LocalDate day, String sportType) {
        // Midday, so the local date is the same one whatever the zone does at its edges.
        return new Activity(UUID.randomUUID(), UUID.randomUUID(),
                day.atTime(12, 0).atZone(ROME).toInstant(), sportType);
    }

    private void noWorkouts() {
        workouts();
    }

    private void workouts(Activity... found) {
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(athlete), any(Instant.class), any(Instant.class)))
                .thenReturn(new ArrayList<>(List.of(found)));
    }
}
