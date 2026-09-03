package app.hybrx.service;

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
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.NewActivity;
import app.hybrx.model.Activity;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;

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
    /** The run, and the moment it was typed into the box three hours later, on one local day. */
    private static final Instant RUN_AT_HALF_SIX = Instant.parse("2026-08-04T18:30:00Z");
    private static final Instant TYPED_AT_HALF_TEN = Instant.parse("2026-08-04T21:29:00Z");

    private ActivityRepository activities;
    private DuplicateWorkoutMerge merge;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        merge = new DuplicateWorkoutMerge(activities, TestClocks.utc());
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


    // ---------- a hand-written record has no clock ----------

    /**
     * The reported case. A run recorded by the watch in the evening, written down by hand at 21:29
     * because the athlete wanted it in the app: <i>"ho fatto sei sedute questa settimana, non
     * tre"</i>. Three hours apart, so the twenty-minute window never had a chance, and the week
     * counted the run twice - {@code WeekProgressRepository} counts rows.
     */
    @Test
    @DisplayName("a run typed in hours after the watch recorded it is the same run")
    void aHandWrittenRunFoldsIntoTheRecordedOne() {
        Activity recorded = strava(RUN_AT_HALF_SIX, 8_500);
        onFile(recorded);

        UUID survivor = merge.mergeInto(ATHLETE, typedIn(TYPED_AT_HALF_TEN, 8_000));

        assertThat(survivor)
                .as("one run, one row - the week counts rows")
                .isEqualTo(recorded.getId());
    }

    /** And in the other order: written down first, synced later, still one row. */
    @Test
    @DisplayName("the sync of a run already written down does not add a second")
    void theSyncFoldsIntoTheHandWrittenOne() {
        Activity typed = manual(TYPED_AT_HALF_TEN, 8_000);
        onFile(typed);

        assertThat(merge.mergeInto(ATHLETE, stravaRun(RUN_AT_HALF_SIX, 8_500)))
                .isEqualTo(typed.getId());
    }

    /**
     * The guard that keeps this from becoming the opposite bug.
     *
     * <p>An athlete who genuinely ran twice and wrote one of them down must end the day with two
     * activities. Once a row has absorbed a recording it is out of the running for the next one, so
     * the second run is stored on its own instead of disappearing into the first.
     */
    @Test
    @DisplayName("one row accounts for one recording, so two real runs stay two")
    void aRowAbsorbsOnlyOneOtherRecording() {
        Activity typed = manual(TYPED_AT_HALF_TEN, 8_000);
        typed.setMergedExternalId("strava-first-run");
        onFile(typed);

        assertThat(merge.mergeInto(ATHLETE, stravaRun(RUN_AT_HALF_SIX.plusSeconds(4 * 3600), 8_400)))
                .as("this one is a workout of its own and has to be stored")
                .isNull();
    }

    /** Two runs the same day, and the athlete wrote down the short one. They are not one workout. */
    @Test
    @DisplayName("distances that contradict each other are two runs, whatever day they share")
    void distanceTellsTwoRunsApart() {
        onFile(manual(TYPED_AT_HALF_TEN, 4_000));

        assertThat(merge.mergeInto(ATHLETE, stravaRun(RUN_AT_HALF_SIX, 12_000)))
                .isNull();
    }

    /**
     * And the day rule belongs to hand-written rows alone.
     *
     * <p>Two provider recordings hours apart are two workouts, both with a real clock behind them.
     * Merging those would delete training the athlete actually did, which is the more expensive
     * mistake of the two.
     */
    @Test
    @DisplayName("two recorded workouts hours apart stay two, even on the same day")
    void theDayRuleDoesNotApplyToRecordedWorkouts() {
        Activity morning = strava(RUN_AT_HALF_SIX, 8_500);
        morning.setSource(Activity.SOURCE_FIT_UPLOAD);
        onFile(morning);

        assertThat(merge.mergeInto(ATHLETE, stravaRun(RUN_AT_HALF_SIX.plusSeconds(5 * 3600), 8_500)))
                .isNull();
    }

    /**
     * Measured beats estimated, and a typed row must not run that rule backwards.
     *
     * <p>The calories on a hand-written row are our own estimate from duration and body mass. The
     * ones on the row it merges into may be what a strap measured, and overwriting those with an
     * estimate is exactly the trade the merge exists to make in the other direction.
     */
    @Test
    @DisplayName("typed-in calories never overwrite a measurement")
    void anEstimateDoesNotOverwriteAMeasurement() {
        Activity recorded = strava(RUN_AT_HALF_SIX, 8_500);
        recorded.setCalories(612);
        onFile(recorded);

        merge.mergeInto(ATHLETE, typedIn(TYPED_AT_HALF_TEN, 8_000));

        assertThat(recorded.getCalories()).isEqualTo(612);
    }


    /**
     * And the widened window is asserted on the query itself, because that is where the defect was.
     *
     * <p>Worth saying plainly: the rules above are all checked against a repository mock that hands
     * back a candidate whatever window it is asked for, so none of them can see the bound the real
     * database applies. The original bug was exactly that bound - twenty minutes either side, while
     * the two rows were three hours apart - and a test suite that mocks the window is blind to it.
     * So this one reads the arguments.
     */
    @Test
    @DisplayName("the search covers the athlete's whole day, not twenty minutes either side")
    void theSearchSpansTheLocalDay() {
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any()))
                .thenReturn(List.of());

        merge.mergeInto(ATHLETE, typedIn(TYPED_AT_HALF_TEN, 8_000));

        ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> to = ArgumentCaptor.forClass(Instant.class);
        verify(activities).findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                any(), from.capture(), to.capture());

        assertThat(from.getValue())
                .as("a run recorded that morning has to be inside the window")
                .isBeforeOrEqualTo(Instant.parse("2026-08-04T00:00:00Z"));
        assertThat(to.getValue())
                .isAfterOrEqualTo(Instant.parse("2026-08-04T23:59:59Z"));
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

    /** A run as a provider recorded it: a real clock, and a distance. */
    private static Activity strava(Instant start, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, SportType.RUNNING.id());
        activity.setSource("strava");
        activity.setExternalId("strava-991");
        activity.setDistanceMeters(new java.math.BigDecimal(metres));
        activity.setDurationSeconds(2700);
        return activity;
    }

    /** The same run as the athlete typed it: stamped when they typed it, not when they ran. */
    private static Activity manual(Instant typedAt, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, typedAt, SportType.RUNNING.id());
        activity.setSource(Activity.SOURCE_MANUAL);
        activity.setExternalId(UUID.randomUUID().toString());
        activity.setDistanceMeters(new java.math.BigDecimal(metres));
        activity.setCalories(500);
        return activity;
    }

    private static NewActivity typedIn(Instant typedAt, int metres) {
        return new NewActivity(typedAt, SportType.RUNNING.id(), 2700, 2700, (double) metres,
                null, null, null, null, null, null, null, 500, null,
                UUID.randomUUID().toString(), Activity.SOURCE_MANUAL, null);
    }

    private static NewActivity stravaRun(Instant start, int metres) {
        return new NewActivity(start, SportType.RUNNING.id(), 2700, 2650, (double) metres,
                141, 167, null, null, null, null, null, 612, null, "strava-991", "strava", null);
    }
}
