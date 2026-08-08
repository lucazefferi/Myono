package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What the eating coach is told, and what it is told to say.
 *
 * <p>Asserted against the source of the prompt rather than by calling a model, for the same reason
 * {@code OneCoachMindTest} does: the interesting property is which facts reach the prompt, and
 * reaching it through a mocked provider would test the mock. What a model then does with those facts
 * is not something a unit test can pin, and pretending otherwise produces a test that passes while the
 * advice is useless.
 *
 * <p>Every line here is a request that was made after reading real advice and finding it generic.
 */
class EatingPromptTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/koraei/service/DashboardCommentService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    /**
     * The planned training, and the instruction to name it.
     *
     * <p>This is the difference between a calorie target and a coach. What somebody should eat this
     * morning depends on whether twenty kilometres are still owed this week — and being told the
     * number without the reason leaves them a figure they cannot check or argue with. So the facts go
     * in and the prompt is told to say which of them it used.
     */
    @Test
    @DisplayName("the eating advice is given the training still outstanding, and told to say so")
    void plannedTrainingReachesThePrompt() throws IOException {
        String source = source();

        assertThat(source).contains("appendTrainingStillPlanned(text, userId)");
        assertThat(source).contains("TRAINING STILL PLANNED THIS WEEK");
        assertThat(source)
                .as("the reasoning is the part worth reading; a bare figure is not advice")
                .contains("SAY which of these you are taking into account");
    }

    /**
     * And told not to invent the part it does not have.
     *
     * <p>The application knows what is outstanding this week. It does not know that the athlete runs
     * at six on Thursday, because dated sessions do not exist yet — so a coach that said "before your
     * session tonight" would be telling the athlete something nobody told it, in the confident voice
     * of something that did know. That is worse than saying less.
     */
    @Test
    @DisplayName("it is forbidden from inventing a day or a time for a session")
    void noInventedSchedule() throws IOException {
        // Matched in two pieces because the rule spans two string literals in the source. Asserting
        // the whole sentence reads better and fails on a line break that changes nothing — which is
        // exactly what it did the first time this ran.
        assertThat(source())
                .as("weekly totals are not a timetable and must not be spoken of as one")
                .contains("Never name a day or a time for")
                .contains("you are told what is outstanding this week, not when it is booked");
    }

    /**
     * Yesterday, in one clause.
     *
     * <p>What replaced the "close the day" button. The reading of a finished day now travels with the
     * advice about the next one, which costs one completion instead of two and needs nobody to
     * remember to press anything in the evening.
     */
    @Test
    @DisplayName("how yesterday finished travels with today's advice")
    void yesterdayReachesThePrompt() throws IOException {
        String source = source();

        assertThat(source).contains("appendYesterdaysEating(text, userId, today.day())");
        assertThat(source).contains("Yesterday they finished on");
        assertThat(source)
                .as("an unlogged day is a day nobody wrote down, not a day nobody ate")
                .contains("do not scold them for it");
    }

    /**
     * Two shapes of answer from one prompt, chosen by the figures.
     *
     * <p>Before the first meal there is nothing to assess and the useful thing is the day ahead; once
     * something is logged the useful thing is what is left of it. Said in the prompt rather than
     * branched in Java, so there is one prompt to maintain and one voice to read.
     */
    @Test
    @DisplayName("an empty day asks for advice, a started day asks for a reading")
    void thePromptAdaptsToTheTimeOfDay() throws IOException {
        String source = source();

        assertThat(source).contains("Nothing has been eaten yet today");
        assertThat(source).contains("Do not assess a");
        assertThat(source).contains("The day is under way");
        assertThat(source)
                .as("what to do about the rest of the day, not a verdict on how it went")
                .contains("not what they should have done");
    }

    /** The boundary is stated, so the coach and the counter agree about which day they mean. */
    @Test
    @DisplayName("the prompt names the day of eating and its 05:00 boundary")
    void theDayIsStated() throws IOException {
        assertThat(source()).contains("a day of eating here runs from 05:00 to 05:00");
    }

    /**
     * The two windows, named, because the application genuinely has two.
     *
     * <p>A target of three sessions a week is a calendar week — over a rolling window it would be
     * nearly full at every moment and mean nothing — so plan percentages count from Monday. The load
     * ratio is an acute:chronic figure and counts back seven days. Both are right, and for a while
     * the prompt claimed they were the same window.
     *
     * <p>Reported as the volume card saying "you have not trained since Monday" beside a list that
     * contained a Sunday run: two true sentences about two different weeks, read as the application
     * contradicting itself. The fix is to name both rather than pick one, and to tell the model which
     * figure belongs to which.
     */
    @Test
    @DisplayName("the prompt names both week boundaries and forbids mixing them")
    void bothWindowsAreNamed() throws IOException {
        String source = source();

        assertThat(source).contains("TWO WINDOWS, AND THEY ARE NOT THE SAME");
        assertThat(source)
                .as("a target is a calendar week; saying so is what stops the two being conflated")
                .contains("means the calendar week");
        assertThat(source)
                .as("and the model is told the apparent contradiction is not one")
                .contains("can both be true");
    }

    /**
     * No box may write a day into its advice, and this one is not about eating at all.
     *
     * <p>Reported from a screenshot: the schedules card, stamped 03/08 00:19, telling the athlete on
     * the evening of the 7th to "concentrate on the light run planned for tomorrow". The stale
     * timestamp was one bug and is fixed elsewhere; this is the other half, and it is the half that
     * survives every refresh policy. Advice is stored and read later by definition, so a sentence
     * containing "tomorrow" is a sentence with an expiry date on it — and nothing in the system knows
     * to take it down.
     *
     * <p>"The next easy run" is true whenever it is read. "Tomorrow, an easy run" is true for a few
     * hours and wrong afterwards, in a way the athlete notices immediately and the application never
     * does.
     */
    @Test
    @DisplayName("no advice may name a day, because it is read on a day it was not written")
    void adviceNeverNamesADay() throws IOException {
        String source = source();

        assertThat(source)
                .as("the rule has to be in the shared rules, not in one section's own block")
                .contains("NEVER say \"tomorrow\", \"today\", \"this evening\" or name a weekday");
        assertThat(source)
                .as("and it has to say what to write instead, or it is a prohibition with no door")
                .contains("Say \"the next");
    }
}
