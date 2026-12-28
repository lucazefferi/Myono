package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.SupportedLanguage;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.Theme;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What "configured enough" means, pinned down.
 *
 * <p>Two questions with different stakes. Incomplete means the coach is guessing; no usable maximum
 * heart rate means nothing can be calculated at all. Conflating them would let the banner say
 * "complete your profile" to someone whose dashboard is empty and cannot say why.
 */
class AthleteProfileTest {

    private static AthleteProfile profile(LocalDate birthDate, BigDecimal weight, BigDecimal height,
            Short maxHr, String goals) {
        return profile(birthDate, weight, height, maxHr, goals, null, null);
    }

    private static AthleteProfile profile(LocalDate birthDate, BigDecimal weight, BigDecimal height,
            Short maxHr, String goals, Sex sex, Lifestyle lifestyle) {
        return new AthleteProfile("Athlete", "a@b.c", birthDate, weight, height, maxHr,
                SupportedLanguage.ENGLISH, Theme.DARK, Accent.ATOMIC, sex, lifestyle, null,
                null, null, null, null, app.myono.model.LookStyle.BENTO, false);
    }

    /** Complete means four fields: how active the athlete is left the list on 28/12, with the question in the setup. */
    private static AthleteProfile complete() {
        return profile(LocalDate.of(1990, 5, 1), new BigDecimal("72.0"), new BigDecimal("178.0"),
                null, "Sub-40 10k", Sex.MALE, null);
    }

    @Test
    @DisplayName("a fresh account, with nothing but a login, is incomplete")
    void freshAccountIsIncomplete() {
        AthleteProfile fresh = profile(null, null, null, null, null);

        assertThat(fresh.isIncomplete()).isTrue();
        assertThat(fresh.cannotComputeTrainingLoad()).isTrue();
    }

    @Test
    @DisplayName("a filled-in profile asks for nothing")
    void completeProfileIsComplete() {
        assertThat(complete().isIncomplete()).isFalse();
        assertThat(complete().cannotComputeTrainingLoad()).isFalse();
    }

    /** A birth date is enough for the 220 − age estimate; a declared value is enough on its own. */
    @Test
    @DisplayName("either a birth date or a declared max HR unblocks the arithmetic")
    void eitherSourceOfMaxHrWillDo() {
        assertThat(profile(LocalDate.of(1990, 5, 1), null, null, null, null)
                .cannotComputeTrainingLoad()).isFalse();
        assertThat(profile(null, null, null, (short) 186, null)
                .cannotComputeTrainingLoad()).isFalse();
    }

    /**
     * The distinction the banner depends on: the numbers work, the advice does not. Losing this
     * would show the alarming message to someone whose dashboard is fine.
     */
    @Test
    @DisplayName("a missing sex leaves the maths working and the coaching guessing")
    void missingSexIsIncompleteButNotBroken() {
        AthleteProfile noSex = profile(LocalDate.of(1990, 5, 1), new BigDecimal("72.0"),
                new BigDecimal("178.0"), null, null);

        assertThat(noSex.isIncomplete()).isTrue();
        assertThat(noSex.cannotComputeTrainingLoad()).isFalse();
    }

    @Test
    @DisplayName("weight and height are each enough on their own to keep it incomplete")
    void bodyMetricsAreBothRequired() {
        assertThat(profile(LocalDate.of(1990, 5, 1), null, new BigDecimal("178.0"), null, "Race")
                .isIncomplete()).isTrue();
        assertThat(profile(LocalDate.of(1990, 5, 1), new BigDecimal("72.0"), null, null, "Race")
                .isIncomplete()).isTrue();
    }
}
