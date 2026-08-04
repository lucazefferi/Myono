package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.model.DashboardBox;

/**
 * When a piece of advice stops being an answer to the current question.
 *
 * <p>Three times an athlete reported the same thing: the sentence under a card describing a
 * situation that had passed. The rules were all about <em>events</em> — a workout landed, the day
 * turned — and the case that kept getting through was none of them. On Monday at 00:19 the coach
 * wrote "your week is at 162% of your usual, an excessive load"; at 02:06 the tile above it read
 * "0% of the 3 sessions you set yourself". No workout, no new day. The figures had been recomputed
 * on a different basis and the sentence had not noticed.
 *
 * <p>So the first rule now is the general one: if the figures moved, the sentence about them is out
 * of date. The event rules are what is left underneath it.
 */
class BoxAdviceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 3);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);
    private static final LocalDate NEXT_MONDAY = MONDAY.plusDays(7);

    /** The figures the advice was written from, unchanged since. */
    private static final String SAME_FACTS = "0/plan/100/0/none";

    private static BoxAdvice written(LocalDate day, boolean stale, int writesToday) {
        return new BoxAdvice("Solid week.", Instant.now(), day, stale, writesToday, SAME_FACTS);
    }

    // ---------- the rule that was missing ----------

    /**
     * The reported failure, as an assertion. Same day, nothing marked stale, no event of any kind —
     * only a percentage that is no longer the percentage the sentence quotes.
     */
    @Test
    @DisplayName("figures that have moved make the advice stale, with no event at all")
    void movedFiguresAreEnough() {
        BoxAdvice writtenAt162 = new BoxAdvice("Your week is at 162%.", Instant.now(),
                MONDAY, false, 1, "162/usual/52/0/none");

        assertThat(writtenAt162.needsRewriting(DashboardBox.LOAD, MONDAY, "0/plan/100/0/none"))
                .as("the tile now says 0%% of the plan; the sentence still says 162%%")
                .isTrue();
        assertThat(writtenAt162.needsRewriting(DashboardBox.LOAD, MONDAY, "162/usual/52/0/none"))
                .as("unchanged figures, same day: nothing to rewrite")
                .isFalse();
    }

    /** Advice written before the column existed cannot prove it is current, so it is not. */
    @Test
    @DisplayName("advice with no fingerprint counts as out of date")
    void unknownFactsMeanStale() {
        BoxAdvice old = new BoxAdvice("Anything.", Instant.now(), MONDAY, false, 1, null);

        assertThat(old.needsRewriting(DashboardBox.LAST_SESSION, MONDAY, SAME_FACTS)).isTrue();
    }

    /** Except for the box nothing rewrites unasked — the button is still the only author there. */
    @Test
    @DisplayName("moved figures do not trigger the boxes that only speak when spoken to")
    void theQuietBoxesStayQuiet() {
        BoxAdvice old = new BoxAdvice("Anything.", Instant.now(), MONDAY, false, 1, "old");

        assertThat(old.needsRewriting(DashboardBox.NUTRITION, MONDAY, SAME_FACTS)).isFalse();
        assertThat(old.needsRewriting(DashboardBox.VOLUME, MONDAY, SAME_FACTS)).isFalse();
        assertThat(old.needsRewriting(DashboardBox.PLANS, MONDAY, SAME_FACTS)).isFalse();
    }

    // ---------- the event rules underneath ----------

    @Test
    @DisplayName("the last session waits for something to happen, however old the advice is")
    void onEventIgnoresTheCalendar() {
        // A month later, with nothing trained since and nothing moved, the advice about the last
        // session is still about the last session.
        assertThat(written(MONDAY, false, 1)
                .needsRewriting(DashboardBox.LAST_SESSION, NEXT_MONDAY, SAME_FACTS)).isFalse();
        assertThat(written(MONDAY, true, 1)
                .needsRewriting(DashboardBox.LAST_SESSION, MONDAY, SAME_FACTS)).isTrue();
    }

    @Test
    @DisplayName("the load tiles turn over daily")
    void dailyTurnsOverWithTheDay() {
        assertThat(written(MONDAY, false, 1).needsRewriting(DashboardBox.LOAD, MONDAY, SAME_FACTS))
                .isFalse();
        assertThat(written(MONDAY, false, 1).needsRewriting(DashboardBox.LOAD, TUESDAY, SAME_FACTS))
                .isTrue();
    }

    @Test
    @DisplayName("stale means out of date for every box that writes unprompted")
    void staleAlwaysMeansRewrite() {
        for (DashboardBox box : DashboardBox.values()) {
            if (!box.writesUnprompted()) {
                continue;
            }
            assertThat(written(MONDAY, true, 0).needsRewriting(box, MONDAY, SAME_FACTS))
                    .as("%s must honour stale", box)
                    .isTrue();
        }
    }

    /**
     * Four cards each writing three sentences of advice, from four separate calls, is four coaches
     * who have not met. Two of them stopped talking unless asked.
     */
    @Test
    @DisplayName("only the load tile and the last session write without being asked")
    void twoVoicesRatherThanFour() {
        assertThat(DashboardBox.LOAD.writesUnprompted()).isTrue();
        assertThat(DashboardBox.LAST_SESSION.writesUnprompted()).isTrue();

        assertThat(DashboardBox.VOLUME.writesUnprompted()).isFalse();
        assertThat(DashboardBox.PLANS.writesUnprompted()).isFalse();
        assertThat(DashboardBox.NUTRITION.writesUnprompted()).isFalse();
    }

    @Test
    @DisplayName("the nutrition card is never rewritten except by the button")
    void onRequestNeverRewritesItself() {
        assertThat(written(MONDAY, true, 0)
                .needsRewriting(DashboardBox.NUTRITION, NEXT_MONDAY, SAME_FACTS)).isFalse();
    }

    // ---------- and whether what is on file may be shown at all ----------

    /**
     * The failure this pair of tests exists for, found by two people comparing their phones.
     *
     * <p>One had closed the day and had the verdict on his nutrition card with the button reading
     * "update the verdict"; the other had not and had a button reading "close the day". That part was
     * correct — one button, two labels. What it exposed is what happens to the first phone at
     * midnight: the verdict is stored per box, not per day, and the page reads every row whatever day
     * it was written on. So a sentence about last night's 250 kcal survives into a morning whose
     * tiles read 0, and the card offers to <em>update</em> a verdict on a day nothing has been eaten
     * in yet.
     *
     * <p>None of the freshness rules could catch it, which is why the rule is a separate one:
     * {@code needsRewriting} is false for this box by design, and the page skips boxes that do not
     * write unprompted when deciding what to fetch. Being current and being showable are two
     * questions, and only the first one had an answer.
     */
    @Test
    @DisplayName("last night's verdict on the eating is not shown against today's figures")
    void theNutritionVerdictDoesNotSurviveMidnight() {
        BoxAdvice lastNight = written(MONDAY, false, 1);

        assertThat(lastNight.isAbout(DashboardBox.NUTRITION, MONDAY))
                .as("the same day it was written: this is the verdict the athlete asked for")
                .isTrue();
        assertThat(lastNight.isAbout(DashboardBox.NUTRITION, TUESDAY))
                .as("its subject is one day's eating, and that day is over")
                .isFalse();
    }

    /**
     * The other four are the opposite case, and stay the opposite case. Their subjects outlive a
     * date: the last session is the last session until another one lands, the volume chart covers
     * eight weeks, and the timestamp under each one says which day the sentence belongs to.
     */
    @Test
    @DisplayName("every other box's advice keeps showing, whatever day it was written on")
    void theOtherBoxesAreNotDated() {
        for (DashboardBox box : DashboardBox.values()) {
            if (box.isOnRequest()) {
                continue;
            }
            assertThat(written(MONDAY, false, 1).isAbout(box, NEXT_MONDAY))
                    .as("%s does not measure a single day, so a week later is still its answer", box)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("two rewrites a day, and the count resets when the day does")
    void twoADay() {
        assertThat(written(MONDAY, false, 0).writesLeftToday(MONDAY, 2)).isEqualTo(2);
        assertThat(written(MONDAY, false, 2).writesLeftToday(MONDAY, 2)).isZero();
        assertThat(written(MONDAY, false, 2).writesLeftToday(TUESDAY, 2)).isEqualTo(2);
    }
}
