package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The rule that decides whether "in ritardo" is a true thing to say.
 *
 * <p>Reported from production, in the plainest possible terms: <i>"Come porcoddio faccio ad essere in
 * ritardo alla corsa se è lunedì e oggi era un programma pesi, che ho fatto??"</i> The card had
 * written <i>"Sei in ritardo sulla corsa, e questo potrebbe costarti nel lungo periodo"</i> on day one
 * of seven, to somebody who had done exactly what that day asked of them.
 *
 * <p>He is right and the application was wrong in a way no amount of prompt wording would have fixed:
 * the coach was handed "0 of 25 km" and left to decide what it meant. A fraction of a week says
 * nothing until you know how much of the week was available. So the judgement moved into code, and
 * this is it — three states, and the arithmetic that separates them.
 */
class WeekPaceTest {

    /**
     * The reported case. Monday, seven days left, running not booked yet.
     *
     * <p>Whatever else is true, this may not come out as BEHIND — and it must not depend on how many
     * kilometres are outstanding, because on a Monday every kilometre of the week is outstanding.
     */
    @Test
    @DisplayName("a Monday with nothing booked is unplanned, never late")
    void mondayIsNeverLate() {
        assertThat(WeekPace.of(1, 7)).isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(2, 7)).isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(2, 7).isLate()).isFalse();
    }

    @Test
    @DisplayName("everything booked is on track, whatever day it is")
    void nothingOutstandingIsOnTrack() {
        assertThat(WeekPace.of(0, 7)).isEqualTo(WeekPace.COVERED);
        assertThat(WeekPace.of(0, 1)).isEqualTo(WeekPace.COVERED);
        assertThat(WeekPace.of(0, 1).isLate()).isFalse();
    }

    /**
     * Late is arithmetic that does not fit, and nothing else.
     *
     * <p>Two disciplines with one day left cannot both happen, so that is genuinely behind. Two with
     * two days left is one each: tight, possible, and calling it late would be the same mistake in a
     * smaller size.
     */
    @Test
    @DisplayName("late is more disciplines outstanding than days remaining")
    void lateIsWhenItDoesNotFit() {
        assertThat(WeekPace.of(2, 1)).isEqualTo(WeekPace.BEHIND);
        assertThat(WeekPace.of(2, 1).isLate()).isTrue();
        assertThat(WeekPace.of(2, 2))
                .as("exactly enough days is one session each, which fits")
                .isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(3, 2)).isEqualTo(WeekPace.BEHIND);
    }

    /**
     * Sunday, with something still outstanding.
     *
     * <p>One discipline and one day is the last chance rather than a lost cause — it fits. Nothing
     * fits in zero days, which is the Sunday-night state the week-ending block speaks to separately.
     */
    @Test
    @DisplayName("the last day still counts as a day")
    void theLastDayCounts() {
        assertThat(WeekPace.of(1, 1)).isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(1, 0)).isEqualTo(WeekPace.BEHIND);
    }
}
