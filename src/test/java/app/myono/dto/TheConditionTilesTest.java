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
 * The four tiles under the workouts in the condition sheet (21/12, the confirmed mock): sleep, check-up, steps and pains, each
 * fine, weighing or missing, with one word and no points.
 */
class TheConditionTilesTest {

    @Test
    @DisplayName("niente che pesa e niente che manca: quattro tessere, il check-up «Fatto», i dolori «Nessuno»")
    void allFine() {
        List<Tile> tiles = new ConditionToday(List.of(), Set.of(), null, true, 0, InstantEnergy.State.READY).tiles();

        assertThat(tiles).extracting(Tile::part).containsExactly("SLEEP", "CHECK_UP", "ENERGY", "PAIN");
        assertThat(tiles).extracting(Tile::icon).containsExactly("moon", "pulse", "bolt", "heart");
        assertThat(tiles).extracting(Tile::state).containsOnly(State.FINE);
        assertThat(tiles).extracting(Tile::word).containsExactly("FINE", "DONE", "ENERGY_READY", "NONE");
    }

    /** Davide, 30/12: «Togli passi e mettici energia». They still take five points off when they spike. */
    @Test
    @DisplayName("i passi hanno una tessera solo il giorno in cui pesano, in fondo; mancanti, non ce l'hanno")
    void theStepsOnlyWhenTheyWeigh() {
        assertThat(new ConditionToday(List.of(), Set.of(Source.STEPS)).tiles()).extracting(Tile::part)
                .containsExactly("SLEEP", "CHECK_UP", "PAIN");
        assertThat(new ConditionToday(List.of(Reason.STEPS_SPIKE), Set.of(), null, true, 0, InstantEnergy.State.LOW).tiles())
                .extracting(Tile::part).containsExactly("SLEEP", "CHECK_UP", "ENERGY", "PAIN", "STEPS");
    }

    @Test
    @DisplayName("l'energia è la terza tessera, al posto dei passi, quando c'è (30/12)")
    void theEnergyIsTheThird() {
        assertThat(energy(InstantEnergy.State.READY)).isEqualTo(new Tile("ENERGY", "bolt", State.FINE, "ENERGY_READY"));
        assertThat(energy(InstantEnergy.State.LOW)).isEqualTo(new Tile("ENERGY", "bolt", State.WEIGHS, "ENERGY_LOW"));
        assertThat(energy(InstantEnergy.State.EMPTY)).isEqualTo(new Tile("ENERGY", "bolt", State.WEIGHS, "ENERGY_EMPTY"));
        assertThat(energy(InstantEnergy.State.UNKNOWN)).isEqualTo(new Tile("ENERGY", "bolt", State.MISSING, "ENERGY_UNKNOWN"));
    }

    private static Tile energy(InstantEnergy.State state) {
        List<Tile> tiles = new ConditionToday(List.of(), Set.of(), null, true, 0, state).tiles();
        assertThat(tiles).hasSize(4);
        return tiles.get(2);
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
                .containsExactly("SLEEP_POOR", "FATIGUE", "PAIN_MODERATE", "STEPS_SPIKE");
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
