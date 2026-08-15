package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The week is Monday to Sunday, and nothing in this application is allowed to think otherwise.
 *
 * <p>Reported from production in one word — "NO!" — against an application that kept measuring a week
 * as the seven days ending today. On a Saturday that put the boundary in the middle of the previous
 * Sunday, so an athlete a few kilometres from closing a Monday-to-Sunday week was judged against a
 * window that contained half of the week before, and the coach proposed a "week" starting tomorrow
 * that ran across the Sunday still to come.
 *
 * <p>Every date in these tests is a real day of a real month, and the weekday is named in the
 * assertion, because that is the only way an off-by-one here is visible: 2026-08-15 is a Saturday and
 * everything this class decides on a Saturday is different from what it decides on a Friday.
 */
class TrainingWeekTest {

    // A real fortnight, so the arithmetic can be read off a calendar rather than trusted.
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 10);
    private static final LocalDate THURSDAY = LocalDate.of(2026, 8, 13);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 8, 14);
    private static final LocalDate SATURDAY = LocalDate.of(2026, 8, 15);
    private static final LocalDate SUNDAY = LocalDate.of(2026, 8, 16);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 8, 17);

    @Test
    @DisplayName("every day of the week belongs to the same Monday and the same Sunday")
    void oneWeekWhicheverDayYouAsk() {
        for (LocalDate day : new LocalDate[] {MONDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY}) {
            TrainingWeek week = TrainingWeek.containing(day);
            assertThat(week.monday()).as("%s", day).isEqualTo(MONDAY);
            assertThat(week.sunday()).as("%s", day).isEqualTo(SUNDAY);
        }
        assertThat(TrainingWeek.containing(NEXT_MONDAY).monday())
                .as("and Monday starts a new one rather than finishing the old")
                .isEqualTo(NEXT_MONDAY);
    }

    @Test
    @DisplayName("the days left count today and stop at Sunday")
    void whatIsLeftOfTheWeek() {
        assertThat(TrainingWeek.containing(MONDAY).daysLeft(MONDAY)).isEqualTo(7);
        assertThat(TrainingWeek.containing(SATURDAY).daysLeft(SATURDAY)).isEqualTo(2);
        assertThat(TrainingWeek.containing(SUNDAY).daysLeft(SUNDAY)).isEqualTo(1);

        // One fewer, and the difference is the whole point: today is a day the athlete is already
        // standing in, not a day to schedule.
        assertThat(TrainingWeek.containing(SUNDAY).daysToPlanInto(SUNDAY)).isZero();
        assertThat(TrainingWeek.dayNumber(SATURDAY)).isEqualTo(6);
    }

    /**
     * Where the line falls, which is the decision the whole report turns on.
     *
     * <p>Friday can still be given a weekend; Saturday cannot be given a week.
     */
    @Test
    @DisplayName("the week is closing on Saturday and Sunday, and not before")
    void whenTheWeekIsSpent() {
        assertThat(TrainingWeek.containing(THURSDAY).isClosing(THURSDAY)).isFalse();
        assertThat(TrainingWeek.containing(FRIDAY).isClosing(FRIDAY)).isFalse();
        assertThat(TrainingWeek.containing(SATURDAY).isClosing(SATURDAY)).isTrue();
        assertThat(TrainingWeek.containing(SUNDAY).isClosing(SUNDAY)).isTrue();
    }

    /**
     * Monday to Friday, a plan is the remainder of this week.
     *
     * <p>Starting tomorrow, and ending on Sunday — not seven days later. The old window ran from
     * tomorrow for seven days, which on a Thursday meant planning through the following Thursday:
     * over the Sunday in the middle and a day past the end of the week after.
     */
    @Test
    @DisplayName("midweek, the plan covers tomorrow through Sunday")
    void midweekPlansTheRemainder() {
        TrainingWeek.Window window = TrainingWeek.planningWindow(THURSDAY);

        assertThat(window.from()).isEqualTo(FRIDAY);
        assertThat(window.to()).isEqualTo(SUNDAY);
        assertThat(window.days()).isEqualTo(3);
        assertThat(window.nextWeek()).isFalse();
        assertThat(window.covers(SUNDAY)).isTrue();
        assertThat(window.covers(NEXT_MONDAY)).as("a day past Sunday is another week").isFalse();
        assertThat(window.covers(THURSDAY)).as("and today is not planned into").isFalse();
    }

    /**
     * From Saturday, a plan is next week, whole.
     *
     * <p>Davide's own words: "programmare la nuova settimana a partire da lunedì". Somebody asking
     * for a week at the weekend is not asking about the day and a half that is left of this one.
     */
    @Test
    @DisplayName("at the weekend, the plan is next Monday to next Sunday")
    void theWeekendPlansTheWeekAhead() {
        for (LocalDate day : new LocalDate[] {SATURDAY, SUNDAY}) {
            TrainingWeek.Window window = TrainingWeek.planningWindow(day);

            assertThat(window.from()).as("%s", day).isEqualTo(NEXT_MONDAY);
            assertThat(window.to()).as("%s", day).isEqualTo(LocalDate.of(2026, 8, 23));
            assertThat(window.days()).isEqualTo(7);
            assertThat(window.nextWeek()).isTrue();
            assertThat(window.covers(SUNDAY))
                    .as("what is left of this week is not planned into")
                    .isFalse();
        }
    }

    /** Nothing has a null day, and a missing one is not "inside the window". */
    @Test
    @DisplayName("a missing day is covered by nothing")
    void nullIsNotADay() {
        assertThat(TrainingWeek.planningWindow(THURSDAY).covers(null)).isFalse();
    }
}
