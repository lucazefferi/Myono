package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SportType;
import app.hybrx.model.WorkoutEffectiveness;

/**
 * Which four figures the last-session card prints, and in what order.
 *
 * <p>The athlete asked for a specific grid when a gym schedule is completed: sets and duration on the
 * top row, heart-rate zone and session quality on the bottom one. A run keeps distance and pace in
 * those first two places. So duration and distance are alternatives rather than additions — that is
 * the rule being tested, and getting it wrong shows up as a five-tile card with the grade pushed onto
 * a third row.
 */
class LastSessionCardTest {

    @Test
    @DisplayName("a finished gym session reads sets, duration, zone and quality")
    void aGymSessionShowsSetsAndDuration() {
        LastSessionCard gym = card(inAppGym(3600), 2, 18);

        assertThat(gym.hasSets()).isTrue();
        assertThat(gym.completedSets()).isEqualTo(18);
        assertThat(gym.showsDuration())
                .as("no distance, so how long it took is the only measure of how much there was")
                .isTrue();
        assertThat(gym.describeDuration()).isEqualTo("1h 0min");
        // The other two tiles are the zone and the grade, both carried on the record.
        assertThat(gym.zone()).isEqualTo(2);
        assertThat(gym.rating().exists()).isTrue();
    }

    @Test
    @DisplayName("a run keeps distance and pace, and does not repeat them as a duration")
    void aRunShowsDistanceAndPace() {
        LastSessionCard run = card(syncedRun(), 4, null);

        assertThat(run.showsDuration())
                .as("a run's duration is its distance divided by its pace: printing all three is "
                        + "printing the same fact twice and pushes the grade onto a third row")
                .isFalse();
        assertThat(run.hasSets()).isFalse();
    }

    @Test
    @DisplayName("a gym session with nothing ticked off shows no sets tile at all")
    void anAbandonedSessionShowsNoSets() {
        // Started and walked away from. "0 serie" on the dashboard is worse than the tile not being
        // there, and the card's rule everywhere else is to leave a figure out rather than print a zero.
        assertThat(card(inAppGym(1200), null, 0).hasSets()).isFalse();
        assertThat(card(syncedRun(), 4, null).hasSets()).isFalse();
    }

    @Test
    @DisplayName("minutes under the hour, hours and minutes past it")
    void durationReadsLikeAPersonWouldSayIt() {
        assertThat(card(inAppGym(2880), null, 12).describeDuration()).isEqualTo("48min");
        assertThat(card(inAppGym(5400), null, 12).describeDuration()).isEqualTo("1h 30min");
        assertThat(card(inAppGym(7380), null, 12).describeDuration()).isEqualTo("2h 3min");
    }

    /**
     * Caught by running the real thing: a session started and finished inside a minute — which is
     * what a walkthrough of the tracker is — showed "DURATA 0min" on the dashboard. Arithmetically
     * right, and it reads as a broken card rather than as a short workout.
     */
    @Test
    @DisplayName("a workout that happened never reads as zero minutes")
    void aShortSessionIsNotZero() {
        assertThat(card(inAppGym(40), null, 8).describeDuration()).isEqualTo("1min");
        assertThat(card(inAppGym(59), null, 8).describeDuration()).isEqualTo("1min");
    }

    @Test
    @DisplayName("a session that recorded no duration shows no duration tile")
    void noDurationNoTile() {
        ActivitySummary noDuration = new ActivitySummary(UUID.randomUUID(), Instant.now(),
                SportType.STRENGTH.id(), "Push day", null, null, null, null, null, null, null, null, null,
                "IN_APP", UUID.randomUUID(), null);

        assertThat(card(noDuration, null, 8).showsDuration()).isFalse();
    }

    private static LastSessionCard card(ActivitySummary activity, Integer zone, Integer sets) {
        return card(activity, zone, sets, null);
    }

    private static LastSessionCard card(ActivitySummary activity, Integer zone, Integer sets,
            Integer volumeKg) {
        return new LastSessionCard(activity, zone,
                WorkoutRating.of(WorkoutEffectiveness.GOOD), sets, volumeKg);
    }

    /**
     * Il tonnellaggio si stampa solo quando c'è: <i>«i palestrati se ne fregano della FC media,
     * tanto è sempre bassa»</i>, ma una seduta a corpo libero non ha un tonnellaggio pari a zero —
     * non si misura in chili, e un riquadro a zero direbbe una cosa falsa.
     */
    @Test
    @DisplayName("il tonnellaggio si stampa se c'e', e zero non e' un tonnellaggio")
    void volumeIsPrintedOnlyWhenThereIsOne() {
        assertThat(card(inAppGym(3600), null, 18, 9480).hasVolume()).isTrue();
        assertThat(card(inAppGym(3600), null, 18, 0).hasVolume())
                .as("a corpo libero: nessun chilo, non zero chili").isFalse();
        assertThat(card(inAppGym(3600), null, 18, null).hasVolume())
                .as("non e' una seduta tracciata qui").isFalse();
    }

    /** A workout tracked in the application: a duration, no distance, no pace. */
    private static ActivitySummary inAppGym(int seconds) {
        return new ActivitySummary(UUID.randomUUID(), Instant.now(), SportType.STRENGTH.id(),
                "Push day", seconds, null, null, null, null, null, null, null, null,
                "IN_APP", UUID.randomUUID(), null);
    }

    /** 6 km at 6:32/km, the run from the athlete's own screenshot. */
    private static ActivitySummary syncedRun() {
        return new ActivitySummary(UUID.randomUUID(), Instant.now(), SportType.RUNNING.id(), null,
                2352, 6000.0, 392.0, 161, 174, null, null, null, null, "STRAVA", null, null);
    }
}
