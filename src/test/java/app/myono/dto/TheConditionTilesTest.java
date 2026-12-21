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
    @DisplayName("niente che pesa e niente che manca: quattro tessere in ordine, i dolori «Nessuno»")
    void allFine() {
        List<Tile> tiles = new ConditionToday(List.of(), Set.of()).tiles();

        assertThat(tiles).extracting(Tile::part).containsExactly("SLEEP", "CHECK_UP", "STEPS", "PAIN");
        assertThat(tiles).extracting(Tile::icon).containsExactly("moon", "pulse", "steps", "heart");
        assertThat(tiles).extracting(Tile::state).containsOnly(State.FINE);
        assertThat(tiles).extracting(Tile::word).containsExactly("FINE", "FINE", "FINE", "NONE");
    }

    @Test
    @DisplayName("il mock: poco sonno pesa, il check-up manca, passi e dolori in ordine")
    void theMock() {
        List<Tile> tiles = new ConditionToday(List.of(Reason.SLEEP_UNDER_6), Set.of(Source.CHECK_UP)).tiles();

        assertThat(tiles).extracting(Tile::state)
                .containsExactly(State.WEIGHS, State.MISSING, State.FINE, State.FINE);
        assertThat(tiles).extracting(Tile::word).containsExactly("SLEEP_SHORT", "MISSING", "FINE", "NONE");
    }

    @Test
    @DisplayName("quello che pesa vince su quello che manca, e ogni parte dice cosa pesa")
    void whatWeighsWins() {
        List<Tile> tiles = new ConditionToday(
                List.of(Reason.SLEEP_QUALITY_1, Reason.FATIGUE_5, Reason.STEPS_SPIKE, Reason.PAIN_MODERATE),
                Set.of(Source.SLEEP, Source.STEPS)).tiles();

        assertThat(tiles).extracting(Tile::state).containsOnly(State.WEIGHS);
        assertThat(tiles).extracting(Tile::word)
                .containsExactly("SLEEP_POOR", "FATIGUE", "STEPS_SPIKE", "PAIN_MODERATE");
    }

    @Test
    @DisplayName("un infortunio aperto si dice prima del dolore; senza check-up di oggi, quello di ieri è «Di ieri»")
    void injuryAndYesterday() {
        List<Tile> tiles = new ConditionToday(List.of(Reason.PAIN_MILD, Reason.INJURY), Set.of(), null, false, 2)
                .tiles();

        assertThat(tiles.get(3).word()).isEqualTo("INJURY");
        assertThat(tiles.get(1).state()).isEqualTo(State.MISSING);
        assertThat(tiles.get(1).word()).isEqualTo("YESTERDAY");
    }
}
