package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * How hard an exercise is pushed (21/12): 0 is to failure (CED), 1 to 5 the reps in reserve, anything else no target.
 */
class EffortTest {

    @Test
    @DisplayName("0 è a cedimento, da 1 a 5 le ripetizioni in riserva, il resto nessun bersaglio")
    void onlyFailureAndFiveInReserveAreKept() {
        assertThat(Effort.valid(0)).isEqualTo((short) 0);
        assertThat(Effort.valid(5)).isEqualTo((short) 5);
        assertThat(Effort.valid(6)).isNull();
        assertThat(Effort.valid(-1)).isNull();
        assertThat(Effort.valid(null)).isNull();
    }

    @Test
    @DisplayName("dal modulo: vuoto è nessun bersaglio, un numero fuori scala anche")
    void theFormReadsTheSameScale() {
        assertThat(Effort.ofForm("")).isNull();
        assertThat(Effort.ofForm(" 2 ")).isEqualTo((short) 2);
        assertThat(Effort.ofForm("0")).isEqualTo((short) 0);
        assertThat(Effort.ofForm("9")).isNull();
        assertThat(Effort.ofForm("due")).isNull();
    }
}
