package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;
import app.myono.model.WorkoutEffectiveness;

/**
 * Which four figures the last-session card prints, and in what order.
 *
 * <p>A gym session has a fixed grid: <i>«deve mostrare SEMPRE durata in alto a sinistra, calorie
 * bruciate in alto a destra, tonnellaggio in basso a sinistra e qualità in basso a destra»</i>. A
 * run keeps distance and pace in the first two places, and there duration and distance are
 * alternatives rather than additions — getting that wrong shows up as a five-tile card with the
 * grade pushed onto a third row.
 */
class LastSessionCardTest {

    @Test
    @DisplayName("una seduta di palestra e' palestra, tracciata qui o arrivata dall'orologio")
    void aGymSessionIsRecognisedBySport() {
        assertThat(card(inAppGym(3600), 2, 9480).isGym()).isTrue();
        ActivitySummary fromWatch = new ActivitySummary(UUID.randomUUID(), Instant.now(),
                "WeightTraining", null, 3000, null, null, 120, 150, null, null, null, 380,
                "WATCH", null, null, null, null);
        assertThat(card(fromWatch, null, null).isGym())
                .as("i pesi registrati dall'orologio prendono la stessa griglia")
                .isTrue();
        assertThat(card(syncedRun(), 4, null).isGym()).isFalse();
    }

    @Test
    @DisplayName("le calorie si stampano se c'e' una stima, e zero non e' una stima")
    void caloriesArePrintedWhenThereIsAnEstimate() {
        assertThat(card(inAppGym(3600, 420), null, 9480).hasCalories()).isTrue();
        assertThat(card(inAppGym(3600, 0), null, 9480).hasCalories()).isFalse();
        assertThat(card(inAppGym(3600), null, 9480).hasCalories())
                .as("senza il peso dell'atleta la stima non si fa, e il riquadro lo dice")
                .isFalse();
    }

    @Test
    @DisplayName("a corpo libero il tonnellaggio e' uno stato, non un numero; dall'orologio manca")
    void bodyweightIsAStateNotAZero() {
        assertThat(card(inAppGym(3600), null, 0).isBodyweight()).isTrue();
        assertThat(card(inAppGym(3600), null, 0).hasVolume()).isFalse();
        assertThat(card(inAppGym(3600), null, null).isBodyweight())
                .as("null e' una seduta non tracciata qui, non una a corpo libero")
                .isFalse();
    }

    @Test
    @DisplayName("a run keeps distance and pace, and does not repeat them as a duration")
    void aRunShowsDistanceAndPace() {
        LastSessionCard run = card(syncedRun(), 4, null);

        // Fino al 13/10 no: «distanza e passo dicono gia' il tempo». Luca, con un trail scritto a mano: «perché non mostra il
        // tempo totale?». Il tempo si legge, non si ricava.
        assertThat(run.showsDuration()).as("a run shows its time beside distance and pace").isTrue();
    }

    /**
     * Luca, 13/10, con la carta della corsa dal vivo: «Perché dice 33min se si sa che il tempo è 33:49?». La carta tagliava
     * i secondi («48min», «1h 30min»), e la pagina dell'allenamento diceva 33:49: due numeri per la stessa corsa. Ora la
     * carta scrive come la pagina, a orologio.
     */
    @Test
    @DisplayName("la durata a orologio, come la pagina dell'allenamento: 33:50, e 1:30:00 oltre l'ora")
    void durationReadsLikeTheWorkoutPage() {
        assertThat(card(inAppGym(2030), null, 12).describeDuration()).isEqualTo("33:50");
        assertThat(card(inAppGym(2880), null, 12).describeDuration()).isEqualTo("48:00");
        assertThat(card(inAppGym(5400), null, 12).describeDuration()).isEqualTo("1:30:00");
        assertThat(card(inAppGym(7385), null, 12).describeDuration()).isEqualTo("2:03:05");
    }

    /**
     * Caught by running the real thing: a session started and finished inside a minute — which is
     * what a walkthrough of the tracker is — showed "DURATA 0min" on the dashboard. Arithmetically
     * right, and it reads as a broken card rather than as a short workout.
     */
    @Test
    @DisplayName("a workout that happened never reads as zero")
    void aShortSessionIsNotZero() {
        assertThat(card(inAppGym(40), null, 8).describeDuration()).isEqualTo("0:40");
        assertThat(card(inAppGym(59), null, 8).describeDuration()).isEqualTo("0:59");
    }

    @Test
    @DisplayName("a session that recorded no duration shows no duration tile")
    void noDurationNoTile() {
        ActivitySummary noDuration = new ActivitySummary(UUID.randomUUID(), Instant.now(),
                SportType.STRENGTH.id(), "Push day", null, null, null, null, null, null, null, null, null,
                "IN_APP", UUID.randomUUID(), null, null, null);

        assertThat(card(noDuration, null, 8).showsDuration()).isFalse();
    }

    private static LastSessionCard card(ActivitySummary activity, Integer zone, Integer volumeKg) {
        return new LastSessionCard(activity, zone,
                WorkoutRating.of(WorkoutEffectiveness.GOOD), volumeKg);
    }

    /**
     * Il tonnellaggio si stampa solo quando c'è: <i>«i palestrati se ne fregano della FC media,
     * tanto è sempre bassa»</i>, ma una seduta a corpo libero non ha un tonnellaggio pari a zero —
     * non si misura in chili, e un riquadro a zero direbbe una cosa falsa.
     */
    @Test
    @DisplayName("il tonnellaggio si stampa se c'e', e zero non e' un tonnellaggio")
    void volumeIsPrintedOnlyWhenThereIsOne() {
        assertThat(card(inAppGym(3600), null, 9480).hasVolume()).isTrue();
        assertThat(card(inAppGym(3600), null, 0).hasVolume())
                .as("a corpo libero: nessun chilo, non zero chili").isFalse();
        assertThat(card(inAppGym(3600), null, null).hasVolume())
                .as("non e' una seduta tracciata qui").isFalse();
    }

    /** A workout tracked in the application: a duration, no distance, no pace. */
    private static ActivitySummary inAppGym(int seconds) {
        return inAppGym(seconds, null);
    }

    private static ActivitySummary inAppGym(int seconds, Integer kcal) {
        return new ActivitySummary(UUID.randomUUID(), Instant.now(), SportType.STRENGTH.id(),
                "Push day", seconds, null, null, null, null, null, null, null, kcal,
                "IN_APP", UUID.randomUUID(), null, null, null);
    }

    /** 6 km at 6:32/km, the run from the athlete's own screenshot. */
    private static ActivitySummary syncedRun() {
        return new ActivitySummary(UUID.randomUUID(), Instant.now(), SportType.RUNNING.id(), null,
                2352, 6000.0, 392.0, 161, 174, null, null, null, null, "WATCH", null, null, null, null);
    }

    /** 23/12, Luca, with 11.539 kg on the page of a workout and 8.149 on its card: «Conta il volume più alto sempre». */
    @Test
    @DisplayName("a card with its muscle map says the map's volume; without one, the sum of the written loads stays")
    void theCardSaysTheMapsVolume() {
        LastSessionCard card = new LastSessionCard(null, null, null, 8149);

        assertThat(card.withMuscles(new MuscleMap(false, 11539, java.util.List.of())).volumeKg()).isEqualTo(11539);
        assertThat(card.withMuscles(null).volumeKg()).isEqualTo(8149);
    }
}
