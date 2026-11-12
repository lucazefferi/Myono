package app.myono.service;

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
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");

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
     * <p>A weekly total is not a timetable. The application knows two strength sessions are
     * outstanding; that does not tell it the athlete lifts at six on Thursday, and a coach saying
     * "before your session tonight" would be telling them something nobody told it, in the confident
     * voice of something that did know.
     *
     * <p>The rule is now a boundary rather than a ban, because dated sessions do exist: the athlete
     * can write down Thursday, and when they have, naming it is reporting rather than inventing. What
     * stays forbidden is attaching a day to <em>these</em> lines — the ones that came from a
     * subtraction — and attaching an hour to a session the athlete deliberately left timeless.
     */
    @Test
    @DisplayName("a day may be named only for a session the athlete actually wrote down")
    void noInventedSchedule() throws IOException {
        // Matched in pieces because the rule spans several string literals in the source. Asserting
        // the whole sentence reads better and fails on a line break that changes nothing — which is
        // exactly what it did the first time this ran.
        assertThat(source())
                .as("weekly totals are not a timetable and must not be spoken of as one")
                .contains("Do not attach a day or a time")
                .contains("they are what is outstanding this week, not when it is")
                .as("and the exception is narrow: only the sessions somebody actually dated")
                .contains("Days may be named only for the sessions the athlete wrote down");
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

    /**
     * The rule against advice that would fit anybody, and the data that makes obeying it possible.
     *
     * <p>Reported as "the coaches' answers are too generic", and the diagnosis was not the model. The
     * schedules card was handed three counts and a list of names — "A-Forza: 9 exercises, 27 sets" —
     * from which no specific sentence exists to be written, while rule 5 quite rightly forbids
     * inventing one. What is left is "plan your gym sessions", which is what anyone says when they
     * have been told nothing.
     *
     * <p>Two halves, and both are needed. The chat already carried the anti-generic rule and the
     * boxes did not, so the rule comes across; and the sessions actually tracked go into the prompt,
     * so there is something specific to obey it with. A rule without the data would only produce a
     * coach apologising that it cannot be specific.
     */
    @Test
    @DisplayName("no box may write a sentence that would fit another athlete")
    void theAntiGenericRuleReachesTheBoxes() throws IOException {
        String source = source();

        assertThat(source).contains("NEVER write a sentence that would fit another athlete");
        assertThat(source)
                .as("naming the actual offenders is what makes the rule enforceable")
                .contains("\"Plan your gym sessions\"");
        assertThat(source)
                .as("and there has to be an honest way out when the data really is thin")
                .contains("say in one sentence what");
    }

    /**
     * The schedules card is given the training, not a count of it.
     *
     * <p>Completion and deviation are the two figures that make gym advice specific: how much of the
     * written session was actually finished, and how far the athlete moved away from what it
     * prescribed. "27 of 30 sets, 4 changed" supports a real recommendation; "27 sets as written"
     * supports nothing.
     */
    @Test
    @DisplayName("the gym prompt carries the sessions tracked, with completion and deviations")
    void theGymPromptCarriesRealSessions() throws IOException {
        String source = source();

        assertThat(source).contains("workouts.recent(userId)");
        assertThat(source).contains("sets completed");
        assertThat(source).contains("changed from what the schedule prescribes");
        assertThat(source)
                .as("an account with nothing at all is told what to record, not given filler")
                .contains("No gym training of any kind on file");
    }

    /**
     * The correction that had to be made hours after the planned-training block shipped.
     *
     * <p>An athlete with a dislocated collarbone in his notes was told to fuel up for "the two
     * strength sessions and the 2.7 km you still have to complete this week". Rule 8 already said the
     * notes override everything; it lost anyway, because the block stated the sessions as concrete
     * outstanding facts and the note was a sentence of prose. Concrete beats prose in a prompt unless
     * you say otherwise in the same place.
     *
     * <p>So the precedence is stated where the targets are listed, not only in the rules — and it has
     * to say what to do <em>instead</em>, or the model quietly drops the discipline and the athlete
     * is left wondering why half their week vanished.
     */
    @Test
    @DisplayName("an outstanding target is never a reason to train around an injury")
    void notesOverrideTheOutstandingTargets() throws IOException {
        String source = source();

        assertThat(source)
                .contains("THESE ARE TARGETS THE ATHLETE SET, NOT COMMITMENTS THEIR BODY CAN STILL MEET");
        assertThat(source)
                .as("the target has to be set aside, not merely mentioned more gently")
                .contains("DOES NOT APPLY");
        assertThat(source)
                .as("and the athlete told why, or they just see a discipline disappear")
                .contains("it is set aside while they recover");
    }

    /**
     * Gym training counts even when it arrived without set-by-set detail.
     *
     * <p>The card told an athlete no gym session had ever been recorded on a day his screen listed
     * one. It was literally true — nothing had been tracked inside the application — and useless,
     * because he had not asked about our data model. A session from a watch is gym training.
     */
    @Test
    @DisplayName("a gym session from a provider is still gym training")
    void liftingCountsWhereverItCameFrom() throws IOException {
        String source = source();

        assertThat(source).contains("Gym sessions recorded from a watch or a provider");
        assertThat(source)
                .as("the sentence that was wrong on a real screen must be impossible to reach")
                .contains("Never tell them they have not");
    }

    /**
     * Breadth, against the pull of the data.
     *
     * <p>Adding cadence, stride and pace made the comments drift onto running form within a day —
     * predictably, because running is the discipline that arrives with figures and lifting arrives
     * with a duration. Having more data about something is not the same as it mattering more, and
     * nothing in the prompt said so.
     */
    @Test
    @DisplayName("the coach is told not to let the richer data choose the subject")
    void dataDensityDoesNotSetThePriority() throws IOException {
        String source = source();

        assertThat(source).contains("DO NOT LET THE RICH DATA DECIDE WHAT YOU TALK ABOUT");
        assertThat(source)
                .as("named as the coach's fault rather than left as a preference")
                .contains("that is a fault in you and not a fact about them");
    }

    /** The boundary is stated, so the coach and the counter agree about which day they mean. */
    @Test
    @DisplayName("the prompt names the day of eating and its 04:00 boundary")
    void theDayIsStated() throws IOException {
        assertThat(source()).contains("a day of eating here runs from 04:00 to 04:00");
    }

    /**
     * The four readings of the week, named, because the page genuinely has four.
     *
     * <p>A target of three sessions a week is a calendar week — over a rolling window it would be
     * nearly full at every moment and mean nothing — so plan percentages count from Monday. The load
     * ratio counts back seven days. Reported as the volume card saying "you have not trained since
     * Monday" beside a list that contained a Sunday run: two true sentences about two different
     * weeks, read as the application contradicting itself.
     *
     * <p>And until 02/10 the prompt said the readiness was measured over the rolling seven days. It is
     * the calendar week's ceiling minus the last three days' fatigue, and the volume chart counts
     * Monday weeks: four readings, of which the prompt named two, one of them wrongly.
     */
    @Test
    @DisplayName("the prompt names the four readings of the week, each with its own stretch of time")
    void theFourReadingsAreNamed() {
        StringBuilder text = new StringBuilder();
        java.time.LocalDate thursday = java.time.LocalDate.of(2026, 10, 1);
        DashboardCommentService.appendTheFourReadings(text, thursday.minusDays(3), thursday.minusDays(6), thursday);
        String block = text.toString();

        assertThat(block).contains("THE WEEK, READ FOUR WAYS")
                .as("a target is a calendar week, with its dates")
                .contains("means the calendar week: Monday 2026-09-28 to Sunday 2026-10-04, of which 2026-10-01 is today")
                .as("the rolling window, with its dates, and what belongs to it")
                .contains("THE LAST 7 DAYS, 2026-09-25 to 2026-10-01: the list of workouts below and the load ratio")
                .as("the readiness is the week minus three days, not the rolling seven")
                .contains("calendar week's ceiling MINUS the fatigue of the last three days")
                .contains("THE PAST WEEKS: the weekly volume chart")
                .as("and the model is told the apparent contradiction is not one")
                .contains("can both be true");
        assertThat(block).as("the false sentence of before")
                .doesNotContain("readiness figure are the ONLY things measured over the rolling seven days");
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
