package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.DashboardBox;

/**
 * The standing rule, in one class: when a workout is recorded or changed in any way, every piece of
 * advice has to take it into account.
 *
 * <p>Reported twice, and the second time with the patience gone. Advice written at 01:14 and 02:29;
 * then a gym session at 13:59, a walk at 15:27, and a page that said the same thing all day. Two
 * separate causes, both here.
 *
 * <p>The fingerprint carried the id of the newest session and nothing else. Training twice in a day
 * moved it once, so the advice was rewritten about the walk and never learnt about the gym; and
 * correcting or deleting an earlier session moved nothing at all, because the newest id had not
 * changed. It now covers the id, the moment and the length of every recent session.
 *
 * <p>The other cause was a ceiling of two rewrites a day, which is asserted gone in
 * {@link #aBoxThatWritesOnItsOwnHasNoDailyCeiling()}.
 */
class TrainingFingerprintTest {

    private static ActivitySummary workout(UUID id, Instant when, int seconds) {
        return new ActivitySummary(id, when, "RUNNING", "Corsa", seconds, 8000.0,
                375.0, 150, 170, 80.0, 90, 240, 600, "WATCH", null, null, null, null);
    }

    /** Everything but the workouts is held constant: they are the only thing under test here. */
    private static DashboardSummary summaryOf(List<ActivitySummary> recent) {
        return new DashboardSummary(80, 1.1, List.of(),
                recent, List.of(),
                DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none());
    }

    private final UUID gym = UUID.randomUUID();
    private final UUID walk = UUID.randomUUID();
    private final Instant morning = Instant.parse("2026-08-10T11:59:00Z");
    private final Instant afternoon = Instant.parse("2026-08-10T13:27:00Z");

    /**
     * Two sessions in one day are two changes, not one.
     *
     * <p>The reported case exactly: gym, then a walk. Under the old fingerprint the second arrival
     * produced the same string as a day with only the walk in it, so whichever advice had already
     * been written stayed.
     */
    @Test
    @DisplayName("a second workout on the same day moves the fingerprint")
    void trainingTwiceInADayIsNoticed() {
        String afterGym = summaryOf(List.of(workout(gym, morning, 5220))).factsFingerprint();
        String afterWalk = summaryOf(List.of(
                workout(walk, afternoon, 1800), workout(gym, morning, 5220))).factsFingerprint();

        assertThat(afterWalk).isNotEqualTo(afterGym);
    }

    /**
     * Correcting when an earlier session happened is a change too.
     *
     * <p>This is the one the old fingerprint could never see: the newest id is identical before and
     * after, so nothing looked stale — while the week, the volume and the readiness figure had all
     * moved underneath the advice.
     */
    @Test
    @DisplayName("moving an earlier session to another day moves the fingerprint")
    void movingAnEarlierSessionIsNoticed() {
        List<ActivitySummary> before = List.of(
                workout(walk, afternoon, 1800), workout(gym, morning, 5220));
        List<ActivitySummary> after = List.of(
                workout(walk, afternoon, 1800), workout(gym, morning.minus(3, ChronoUnit.DAYS), 5220));

        assertThat(summaryOf(after).factsFingerprint())
                .isNotEqualTo(summaryOf(before).factsFingerprint());
    }

    /** And so is deleting one, which used to leave the advice about it standing. */
    @Test
    @DisplayName("deleting a session moves the fingerprint")
    void deletingIsNoticed() {
        assertThat(summaryOf(List.of(workout(gym, morning, 5220))).factsFingerprint())
                .isNotEqualTo(summaryOf(List.of(
                        workout(walk, afternoon, 1800), workout(gym, morning, 5220))).factsFingerprint());
    }

    /**
     * And the other half, which is what keeps this affordable.
     *
     * <p>Opening the application ten times with nothing new must cost nothing. The fingerprint is
     * the whole saving now that the daily ceiling is gone, so if it moved on its own the change
     * would have replaced a coach that ignores you with a bill that never stops.
     */
    @Test
    @DisplayName("nothing new means an identical fingerprint, however often the page is opened")
    void anUnchangedDayCostsNothing() {
        List<ActivitySummary> today = List.of(
                workout(walk, afternoon, 1800), workout(gym, morning, 5220));

        assertThat(summaryOf(today).factsFingerprint())
                .isEqualTo(summaryOf(today).factsFingerprint());
    }

    /**
     * No ceiling on a box that writes on its own.
     *
     * <p>The ceiling was two, and it is what actually froze the page: both were spent before three
     * in the morning, so the afternoon's training could not be acted on however stale the advice
     * was. The saving belongs in the fingerprint, which refuses the rewrites nothing justifies; a
     * ceiling on top of it only ever refuses the ones that were justified.
     */
    @Test
    @DisplayName("a box that writes on its own has no daily ceiling")
    void aBoxThatWritesOnItsOwnHasNoDailyCeiling() {
        assertThat(DashboardBox.LOAD.maxWritesPerDay()).isEqualTo(Integer.MAX_VALUE);
        // The last session has a button since 01/12, and the button's cap, like the eating card's.
        assertThat(DashboardBox.LAST_SESSION.maxWritesPerDay()).isEqualTo(DashboardBox.NUTRITION.maxWritesPerDay());
    }

    /**
     * The one box that keeps a cap, and the reason it is different.
     *
     * <p>Its button is an athlete deciding to spend a completion, not a fact changing underneath
     * one. That is the only place a ceiling protects anybody.
     *
     * <p>Six rather than four since the advice began following the clock: the fingerprint carries
     * which third of the day it is, so morning, afternoon and evening each take a reading of their
     * own before the athlete has pressed anything. Four was those three plus one ask; six leaves the
     * three asks the cap was chosen to buy.
     */
    @Test
    @DisplayName("the card with a button keeps its cap")
    void theAskableCardKeepsItsCap() {
        assertThat(DashboardBox.NUTRITION.maxWritesPerDay()).isEqualTo(6);
    }
}
