package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.ConditionToday.Reason;
import app.myono.dto.ConditionToday.Source;
import app.myono.dto.ConditionToday.Tile;
import app.myono.dto.ConditionToday.Tile.State;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The instruments around the body in the condition sheet (30/12; tiles since 21/12): sleep, energy, check-up and pains, each
 * fine, halfway, weighing or missing, with one word and a ring of ticks, and no points.
 */
class TheConditionTilesTest {

    @Test
    @DisplayName("niente che pesa e niente che manca: quattro tessere, il check-up «Fatto», i dolori «Nessuno»")
    void allFine() {
        List<Tile> tiles = new ConditionToday(List.of(), Set.of(), null, true, 0, InstantEnergy.State.READY).tiles();

        assertThat(tiles).extracting(Tile::part).containsExactly("SLEEP", "ENERGY", "CHECK_UP", "PAIN");
        assertThat(tiles).extracting(Tile::icon).containsExactly("moon", "bolt", "pulse", "heart");
        assertThat(tiles).extracting(Tile::state).containsOnly(State.FINE);
        assertThat(tiles).extracting(Tile::word).containsExactly("FINE", "ENERGY_READY", "DONE", "NONE");
        assertThat(tiles).extracting(Tile::share).as("in ordine: tutte le tacche accese").containsOnly(1.0);
    }

    /** Davide, 30/12: «Togli passi e mettici energia». They still take five points off when they spike. */
    @Test
    @DisplayName("i passi hanno uno strumento solo il giorno in cui pesano, sotto l'energia; mancanti, non ce l'hanno")
    void theStepsOnlyWhenTheyWeigh() {
        assertThat(new ConditionToday(List.of(), Set.of(Source.STEPS)).tiles()).extracting(Tile::part)
                .containsExactly("SLEEP", "CHECK_UP", "PAIN");
        assertThat(new ConditionToday(List.of(Reason.STEPS_SPIKE), Set.of(), null, true, 0, InstantEnergy.State.LOW).tiles())
                .extracting(Tile::part).containsExactly("SLEEP", "ENERGY", "STEPS", "CHECK_UP", "PAIN");
    }

    @Test
    @DisplayName("l'energia sta sotto il sonno, quando c'è: media è gialla, a metà strada (30/12)")
    void theEnergyIsUnderTheSleep() {
        assertThat(energy(InstantEnergy.State.READY)).isEqualTo(new Tile("ENERGY", "bolt", State.FINE, "ENERGY_READY", 1));
        assertThat(energy(InstantEnergy.State.LOW)).isEqualTo(new Tile("ENERGY", "bolt", State.HALFWAY, "ENERGY_LOW", .7));
        assertThat(energy(InstantEnergy.State.EMPTY)).isEqualTo(new Tile("ENERGY", "bolt", State.WEIGHS, "ENERGY_EMPTY", .2));
        assertThat(energy(InstantEnergy.State.UNKNOWN)).isEqualTo(new Tile("ENERGY", "bolt", State.MISSING, "ENERGY_UNKNOWN", 0));
    }

    private static Tile energy(InstantEnergy.State state) {
        List<Tile> tiles = new ConditionToday(List.of(), Set.of(), null, true, 0, state).tiles();
        assertThat(tiles).hasSize(4);
        return tiles.get(1);
    }

    @Test
    @DisplayName("il mock: poco sonno pesa, il check-up manca, dolori in ordine")
    void theMock() {
        List<Tile> tiles = new ConditionToday(List.of(Reason.SLEEP_UNDER_6), Set.of(Source.CHECK_UP)).tiles();

        assertThat(tiles).extracting(Tile::state)
                .containsExactly(State.WEIGHS, State.MISSING, State.FINE);
        assertThat(tiles).extracting(Tile::word).containsExactly("SLEEP_SHORT", "MISSING", "NONE");
    }

    @Test
    @DisplayName("quello che pesa vince su quello che manca, e ogni parte dice cosa pesa")
    void whatWeighsWins() {
        List<Tile> tiles = new ConditionToday(
                List.of(Reason.SLEEP_QUALITY_1, Reason.FATIGUE_5, Reason.STEPS_SPIKE, Reason.PAIN_MODERATE),
                Set.of(Source.SLEEP, Source.STEPS)).tiles();

        assertThat(tiles).extracting(Tile::state).containsOnly(State.WEIGHS);
        assertThat(tiles).extracting(Tile::word)
                .containsExactly("SLEEP_POOR", "STEPS_SPIKE", "FATIGUE", "PAIN_MODERATE");
    }

    /** What weighs more lights less, on every instrument: a ring that filled up with the pain would say the opposite of the others. */
    @Test
    @DisplayName("più una cosa pesa, meno tacche ha accese; quello che manca nessuna, e un recupero appena cominciato almeno una")
    void theMoreItWeighsTheLessIsLit() {
        for (List<Reason> worse : List.of(List.of(Reason.SLEEP_UNDER_7, Reason.SLEEP_UNDER_6, Reason.SLEEP_UNDER_5),
                List.of(Reason.PAIN_MILD, Reason.PAIN_MODERATE, Reason.PAIN_STRONG))) {
            assertThat(worse.stream().map(reason -> new ConditionToday(List.of(reason), Set.of()).tiles().stream()
                    .filter(tile -> tile.state() == State.WEIGHS).findFirst().orElseThrow().share()).toList())
                    .isSortedAccordingTo(java.util.Comparator.reverseOrder()).doesNotHaveDuplicates();
        }
        assertThat(RingTicks.lit(0)).isEqualTo("0 200");
        assertThat(RingTicks.lit(.01)).isEqualTo("1.8 3 0 200");
        assertThat(RingTicks.lit(1)).isEqualTo("1.8 3 ".repeat(36) + "0 200");
    }

    @Test
    @DisplayName("un infortunio aperto si dice prima del dolore; senza check-up di oggi, quello di ieri è «Di ieri»")
    void injuryAndYesterday() {
        List<Tile> tiles = new ConditionToday(List.of(Reason.PAIN_MILD, Reason.INJURY), Set.of(), null, false, 2)
                .tiles();

        assertThat(tiles.get(2).word()).isEqualTo("INJURY");
        assertThat(tiles.get(1).state()).isEqualTo(State.MISSING);
        assertThat(tiles.get(1).word()).isEqualTo("YESTERDAY");
    }
}
