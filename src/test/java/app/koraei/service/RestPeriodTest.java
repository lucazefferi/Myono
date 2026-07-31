package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The rest a schedule does not state.
 *
 * <p>The specification asked the AI for this. It is a rule with a published answer, so it is a rule
 * here instead — instant, free, identical for two athletes with the same schedule, and impossible to
 * rate-limit away. These tests pin the boundaries of the three rep ranges, because an off-by-one
 * there means a set of five triples rests for ninety seconds instead of three minutes, which is a
 * plausible-looking number and therefore the kind of wrong nobody notices by reading.
 */
class RestPeriodTest {

    private final RestPeriod rest = new RestPeriod();

    @ParameterizedTest
    @DisplayName("the rep count decides the rest, at the published boundaries")
    @CsvSource({
        "1,180",    // singles: strength
        "5,180",    // the last rep count that is still strength work
        "6,90",     // the first that is hypertrophy
        "8,90",
        "12,90",    // the last that is hypertrophy
        "13,60",    // the first that is endurance
        "30,60",
    })
    void mapsRepRangesToRest(String reps, int expected) {
        assertThat(rest.suggestFor(reps)).isEqualTo((short) expected);
    }

    /**
     * Free text off a photograph. "8-10" is the commonest way a schedule is written, and reading it
     * as anything other than eight reps would put the whole range in the wrong bucket.
     */
    @ParameterizedTest
    @DisplayName("a written rep range is read from its first number")
    @CsvSource({
        "'8-10',90",
        "'3x5',180",
        "'12 / 10 / 8',90",
        "'15+',60",
        "'  4  ',180",
    })
    void readsTheFirstNumber(String reps, int expected) {
        assertThat(rest.suggestFor(reps)).isEqualTo((short) expected);
    }

    /**
     * No number at all. Ninety seconds is the middle of the three and by far the commonest thing
     * happening in a gym, so it is the least wrong answer available.
     */
    @ParameterizedTest
    @DisplayName("reps with no number fall back to the hypertrophy figure")
    @ValueSource(strings = {"AMRAP", "a cedimento", "max", ""})
    void fallsBackWithoutANumber(String reps) {
        assertThat(rest.suggestFor(reps)).isEqualTo(RestPeriod.HYPERTROPHY_SECONDS);
    }

    @Test
    @DisplayName("no reps at all is the same fallback, not a crash")
    void handlesNoRepsAtAll() {
        assertThat(rest.suggestFor(null)).isEqualTo(RestPeriod.HYPERTROPHY_SECONDS);
    }

    /**
     * The important one. This class knows the textbook; it does not know what the athlete is doing,
     * and a deliberate thirty seconds on a set of five is a training decision, not a gap to fill.
     */
    @Test
    @DisplayName("a rest the athlete wrote down is never overwritten")
    void neverOverwritesTheAthlete() {
        assertThat(rest.fillIfMissing("5", (short) 30)).isEqualTo((short) 30);
        assertThat(rest.fillIfMissing("8", (short) 0)).isEqualTo((short) 0);
        assertThat(rest.fillIfMissing("8", (short) 300)).isEqualTo((short) 300);
    }

    @Test
    @DisplayName("only a missing rest is filled in")
    void fillsOnlyWhatIsMissing() {
        assertThat(rest.fillIfMissing("5", null)).isEqualTo(RestPeriod.STRENGTH_SECONDS);
        assertThat(rest.fillIfMissing("20", null)).isEqualTo(RestPeriod.ENDURANCE_SECONDS);
    }

    /** A pasted phone number is not a rep count, and must not become an integer overflow either. */
    @Test
    @DisplayName("an absurd number is handled, not parsed whole")
    void survivesNonsense() {
        assertThat(rest.suggestFor("999999999999999")).isEqualTo(RestPeriod.ENDURANCE_SECONDS);
    }
}
