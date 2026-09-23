package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import app.hybrx.repository.ActivitySourceRepository;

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
    private ActivitySourceRepository sources;
    private DuplicateWorkoutMerge merge;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        sources = mock(ActivitySourceRepository.class);
        merge = new DuplicateWorkoutMerge(activities, sources);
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
        assertThat(fromTheApp.getMergedExternalId()).isNull();
        verify(sources).record(eq(ATHLETE), eq(fromTheApp.getId()), any(NewActivity.class));
    }

    @Test
    @DisplayName("what the newcomer measured fills what the survivor did not know")
    void theSurvivorLearnsFromTheNewcomer() {
        Activity fromTheApp = inApp(EIGHT_AM);
        fromTheApp.setCalories(300);
        onFile(fromTheApp);

        merge.mergeInto(ATHLETE, fromStrava(EIGHT_AM));

        assertThat(fromTheApp.getAvgHr()).as("no heart rate in the app; the strap had one").isEqualTo((short) 132);
        assertThat(fromTheApp.getAvgPowerWatts()).isEqualTo((short) 210);
        assertThat(fromTheApp.getMaxPowerWatts()).isEqualTo((short) 480);
        assertThat(fromTheApp.getAvgCadence()).isEqualTo((short) 88);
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


    // ---------- two workouts on one day are two workouts ----------

    /**
     * The rule that replaced the one this class tried first.
     *
     * <p>It briefly matched a hand-written entry on the <em>day</em> rather than the minute, because
     * such an entry is stamped when it was typed and can be hours from its own recording. That fixed
     * one case and broke a better one: <i>"più allenamenti dello stesso tipo in un giorno contano
     * come uno ma non devono fondersi"</i>. Two runs in a day are two runs and belong in the history
     * separately; the double count they used to cause is fixed in the counting instead, in
     * {@code ActivityQueryRepository.weekTotalsBySportSince}, which counts days.
     */
    @Test
    @DisplayName("two runs on one day stay two rows, however they were recorded")
    void twoRunsOnOneDayAreNeverFolded() {
        onFile(manual(Instant.parse("2026-09-01T10:28:00Z"), 2_200));

        assertThat(merge.mergeInto(ATHLETE, stravaRun(Instant.parse("2026-09-01T19:20:00Z"), 5_000)))
                .as("the evening run is a workout of its own and has to be stored")
                .isNull();
    }

    /**
     * A canonical row can now account for any number of provider observations.
     *
     * <p>Provider count no longer decides identity. Sport, time, duration and distance still stop
     * two real sessions from becoming one, which would be worse than showing a duplicate because
     * nothing on screen could say what disappeared.
     */
    @Test
    @DisplayName("a row that already has a legacy merge can accept a third provider")
    void aRowCanContainMoreThanTwoRecordings() {
        Activity typed = manual(EIGHT_AM, 8_000);
        typed.setMergedExternalId("strava-first-run");
        onFile(typed);

        assertThat(merge.mergeInto(ATHLETE, stravaRun(EIGHT_AM.plusSeconds(300), 8_400)))
                .isEqualTo(typed.getId());
        verify(sources).record(eq(ATHLETE), eq(typed.getId()), any(NewActivity.class));
    }

    @Test
    @DisplayName("contradictory distance prevents a time-only false merge")
    void contradictoryDistanceDoesNotMerge() {
        onFile(strava(EIGHT_AM, 1_000));

        assertThat(merge.mergeInto(ATHLETE, stravaRun(EIGHT_AM.plusSeconds(60), 10_000))).isNull();
        verify(activities, never()).save(any());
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
        Activity recorded = strava(EIGHT_AM, 8_500);
        recorded.setCalories(612);
        onFile(recorded);

        merge.mergeInto(ATHLETE, typedIn(EIGHT_AM.plusSeconds(300), 8_000));

        assertThat(recorded.getCalories()).isEqualTo(612);
    }

    // ---------- fixtures ----------

    /**
     * Scan S-072: the other order. The watch synced first, and the session is finished in the
     * application afterwards - which now merges instead of being stored as a second workout. The
     * application's calories are our estimate, so the watch's measurement stays.
     */
    @Test
    @DisplayName("a session finished here after the watch synced it joins the watch's row and keeps its calories")
    void anInAppSessionJoinsTheWatchRow() {
        Activity fromTheWatch = new Activity(UUID.randomUUID(), ATHLETE, EIGHT_AM, SportType.STRENGTH.id());
        fromTheWatch.setSource("strava");
        fromTheWatch.setExternalId("strava-991");
        fromTheWatch.setDurationSeconds(3600);
        fromTheWatch.setCalories(455);
        onFile(fromTheWatch);
        NewActivity finishedHere = new NewActivity(EIGHT_AM.plusSeconds(4 * 60), SportType.STRENGTH.id(),
                3500, null, null, null, null, null, null, null, null, null, 320, null,
                "the-session-id", Activity.SOURCE_IN_APP, null);

        UUID survivor = merge.mergeInto(ATHLETE, finishedHere);

        assertThat(survivor).isEqualTo(fromTheWatch.getId());
        assertThat(fromTheWatch.getCalories()).as("measured beats our estimate").isEqualTo(455);
    }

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
                210, 480, 88, null, 455, null, "strava-991", "strava", null);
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
