package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.NewActivity;
import app.koraei.model.Activity;
import app.koraei.model.SportType;
import app.koraei.repository.ActivityRepository;

/**
 * When two recordings are one workout, and — more importantly — when they are not.
 *
 * <p>The reported symptom was a gym session appearing twice, once from the application and once from
 * Strava. The cost was underneath it: the week's totals are {@code count(*)} and {@code sum(distance)}
 * over these rows, so a duplicate is two sessions and twice the distance in the figures the readiness
 * ring, the acute:chronic ratio and every coach prompt are built from.
 *
 * <p>A merge is destructive of information in one direction — two workouts collapsed into one cannot
 * be told apart afterwards — so the tests that matter most here are the ones about <em>refusing</em>
 * to merge.
 */
class DuplicateWorkoutMergeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant EIGHT_AM = Instant.parse("2026-08-04T08:00:00Z");

    private ActivityRepository activities;
    private DuplicateWorkoutMerge merge;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        merge = new DuplicateWorkoutMerge(activities);
    }

    // ---------- what is one workout ----------

    @Test
    @DisplayName("the same session from two sources becomes one row, not two")
    void twoRecordingsOfOneSession() {
        Activity fromTheApp = inApp(EIGHT_AM);
        onFile(fromTheApp);

        UUID survivor = merge.mergeInto(ATHLETE, fromStrava(EIGHT_AM.plusSeconds(7 * 60)));

        assertThat(survivor)
                .as("the caller is handed the surviving row and stores nothing new")
                .isEqualTo(fromTheApp.getId());
        verify(activities).save(fromTheApp);
    }

    /**
     * The row that was here first survives, and that is not sentiment about age.
     *
     * <p>An in-app session's activity carries the workout session's id in {@code external_id}, and
     * that link is the only way the card finds the sets the athlete ticked off. Replacing the row
     * with the provider's copy would keep better numbers and silently lose the sets.
     */
    @Test
    @DisplayName("the row already on file survives, keeping its link to the tracked sets")
    void theExistingRowKeepsItsIdentity() {
        Activity fromTheApp = inApp(EIGHT_AM);
        onFile(fromTheApp);

        merge.mergeInto(ATHLETE, fromStrava(EIGHT_AM));

        assertThat(fromTheApp.getSource()).isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(fromTheApp.getExternalId())
                .as("the session id, which is how the sets are found")
                .isEqualTo("the-session-id");
        assertThat(fromTheApp.getMergedExternalId())
                .as("and the provider's id, so the next sync knows this workout is already here")
                .isEqualTo("strava-991");
    }

    @Test
    @DisplayName("what the newcomer measured fills what the survivor did not know")
    void theSurvivorLearnsFromTheNewcomer() {
        Activity fromTheApp = inApp(EIGHT_AM);
        fromTheApp.setCalories(300);
        onFile(fromTheApp);

        merge.mergeInto(ATHLETE, fromStrava(EIGHT_AM));

        assertThat(fromTheApp.getAvgHr()).as("no heart rate in the app; the strap had one").isEqualTo((short) 132);
        assertThat(fromTheApp.getCalories())
                .as("a measured figure replaces our own MET estimate, which is the point for a gym session")
                .isEqualTo(455);
    }

    // ---------- what is not one workout ----------

    /**
     * The assertion that keeps this class safe. A run and weights inside the same twenty minutes is a
     * normal morning, and collapsing them would delete a session from the athlete's week.
     */
    @Test
    @DisplayName("two different sports close together stay two workouts")
    void differentSportsAreNeverMerged() {
        onFile(inApp(EIGHT_AM));

        UUID survivor = merge.mergeInto(ATHLETE,
                new NewActivity(EIGHT_AM.plusSeconds(300), SportType.RUNNING.id(), 1800, 1800,
                        5000.0, 150, 170, 300.0, null, null, null, 40.0, 400, 60.0,
                        "strava-991", "strava", null));

        assertThat(survivor).isNull();
        verify(activities, never()).save(any());
    }

    @Test
    @DisplayName("two workouts far enough apart stay two workouts")
    void aLaterSessionIsNotTheSameSession() {
        // Nothing inside the window, which is what the repository would return.
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any())).thenReturn(List.of());

        assertThat(merge.mergeInto(ATHLETE, fromStrava(EIGHT_AM.plusSeconds(3 * 3600)))).isNull();
    }

    /**
     * Two records from the same source are two records that source knows about separately, and its
     * own external ids already keep them apart. Merging them would be this class inventing a
     * duplicate that the provider never reported.
     */
    @Test
    @DisplayName("two activities from the same source are never merged into each other")
    void theSameSourceIsNeverItsOwnDuplicate() {
        Activity earlierStrava = new Activity(UUID.randomUUID(), ATHLETE, EIGHT_AM,
                SportType.STRENGTH.id());
        earlierStrava.setSource("strava");
        earlierStrava.setExternalId("strava-990");
        onFile(earlierStrava);

        assertThat(merge.mergeInto(ATHLETE, fromStrava(EIGHT_AM.plusSeconds(600)))).isNull();
    }

    @Test
    @DisplayName("an import with no start time is left alone rather than guessed at")
    void noStartTimeNoMerge() {
        assertThat(merge.mergeInto(ATHLETE,
                new NewActivity(null, SportType.STRENGTH.id(), 3600, null, null, null, null, null,
                        null, null, null, null, null, null, "strava-991", "strava", null)))
                .isNull();
        verify(activities, never())
                .findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any());
    }

    // ---------- fixtures ----------

    private void onFile(Activity existing) {
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any())).thenReturn(List.of(existing));
    }

    private static Activity inApp(Instant start) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, SportType.STRENGTH.id());
        activity.setSource(Activity.SOURCE_IN_APP);
        activity.setExternalId("the-session-id");
        activity.setDurationSeconds(3600);
        return activity;
    }

    /** A gym session as a provider reports it: a heart rate and measured calories, no session id. */
    private static NewActivity fromStrava(Instant start) {
        return new NewActivity(start, SportType.STRENGTH.id(), 3600, 3400, null, 132, 158, null,
                null, null, null, null, 455, null, "strava-991", "strava", null);
    }
}
