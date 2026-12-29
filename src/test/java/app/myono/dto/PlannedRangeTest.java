package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Doing what a range asks is not changing it (29/12, Davide: «Modificato rispetto al piano» stood on ten repetitions of «10-15»). The
 * same cases as {@code mobile/tests/the-plan-lights-up.test.mjs}: app.js asks the same question while one types.
 */
class PlannedRangeTest {

    @ParameterizedTest
    @CsvSource({ "10-15, 10, true", "10-15, 15, true", "10 - 15, 12, true", "10-15, 10-15, true", "10-15, 9, false",
            "10-15, 16, false", "8, 8, true", "8, 10, false", "10-15, 10+2, false", "max, 12, false", "max, max, true" })
    @DisplayName("le ripetizioni dentro l'intervallo sono quelle della scheda")
    void repetitions(String planned, String done, boolean holds) {
        assertThat(PlannedRange.holds(planned, done)).isEqualTo(holds);
    }

    @Test
    @DisplayName("il recupero dentro «90-120» è quello della scheda; uno vuoto no")
    void rest() {
        Short from = 90;
        Short upTo = 120;
        assertThat(PlannedRange.holds(from, upTo, (short) 120)).isTrue();
        assertThat(PlannedRange.holds(from, upTo, (short) 121)).isFalse();
        assertThat(PlannedRange.holds(from, null, (short) 91)).isFalse();
        assertThat(PlannedRange.holds(from, upTo, (Short) null)).isFalse();
        assertThat(PlannedRange.holds(null, null, (Short) null)).isTrue();
        assertThat(PlannedRange.holds("8", null)).isFalse();
    }
}
