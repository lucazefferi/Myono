package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.model.DashboardBox;

/**
 * When a box's advice stops answering the question it was written for.
 *
 * <p>The rule used to be "once a day", which is an arbitrary moment: advice about the run you have
 * just finished is worth reading when you finish it, and advice about an eight-week chart does not
 * need rewriting because one run landed. Each box now says what it measures and this decides.
 */
class BoxAdviceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 3);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);
    private static final LocalDate NEXT_MONDAY = MONDAY.plusDays(7);
    private static final LocalDate SUNDAY = MONDAY.plusDays(6);

    private static BoxAdvice written(LocalDate day, boolean stale, int writesToday) {
        return new BoxAdvice("Solid week.", Instant.now(), day, stale, writesToday);
    }

    @Test
    @DisplayName("the last session waits for something to happen, however old the advice is")
    void onEventIgnoresTheCalendar() {
        BoxAdvice old = written(MONDAY, false, 1);

        // A month later, with nothing trained since, the advice about the last session is still
        // about the last session. Rewriting it on a timetable would spend a completion to say the
        // same thing about the same workout.
        assertThat(old.needsRewriting(DashboardBox.LAST_SESSION, NEXT_MONDAY)).isFalse();
        assertThat(written(MONDAY, true, 1).needsRewriting(DashboardBox.LAST_SESSION, MONDAY))
                .isTrue();
    }

    @Test
    @DisplayName("the load tiles turn over daily")
    void dailyTurnsOverWithTheDay() {
        assertThat(written(MONDAY, false, 1).needsRewriting(DashboardBox.LOAD, MONDAY)).isFalse();
        assertThat(written(MONDAY, false, 1).needsRewriting(DashboardBox.LOAD, TUESDAY)).isTrue();
    }

    @Test
    @DisplayName("stale means out of date for every box, including the ones on a clock")
    void staleAlwaysMeansRewrite() {
        // A seven-day rolling figure should not be rewritten because one run landed - and that is
        // enforced by BoxAdviceFreshness, which does not name this box among the ones a workout
        // invalidates. It is not enforced by making the flag inert here, which would leave a
        // "rewrite everything" instruction silently skipping one box.
        for (DashboardBox box : DashboardBox.values()) {
            if (box.isOnRequest()) {
                continue;
            }
            assertThat(written(MONDAY, true, 0).needsRewriting(box, MONDAY))
                    .as("%s must honour stale", box)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("the volume chart turns over with the week, not with the day")
    void weeklyHoldsUntilTheWeekTurns() {
        assertThat(written(MONDAY, false, 1).needsRewriting(DashboardBox.VOLUME, SUNDAY)).isFalse();
        assertThat(written(MONDAY, false, 1).needsRewriting(DashboardBox.VOLUME, NEXT_MONDAY))
                .isTrue();
    }

    @Test
    @DisplayName("the nutrition card is never rewritten except by the button")
    void onRequestNeverRewritesItself() {
        // Whatever has happened and however old it is: a verdict on a day's eating is asked for.
        assertThat(written(MONDAY, true, 0).needsRewriting(DashboardBox.NUTRITION, NEXT_MONDAY))
                .isFalse();
    }

    @Test
    @DisplayName("two rewrites a day, and the count restarts with the day")
    void twoADay() {
        assertThat(written(MONDAY, true, 0).writesLeftToday(MONDAY, 2)).isEqualTo(2);
        assertThat(written(MONDAY, true, 2).writesLeftToday(MONDAY, 2)).isZero();
        // Yesterday's count is not today's. Nothing resets it; it simply stops applying.
        assertThat(written(MONDAY, true, 2).writesLeftToday(TUESDAY, 2)).isEqualTo(2);
    }
}
