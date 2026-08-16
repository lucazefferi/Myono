package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Three reports from one screenshot, and they are all the same failure: the coach was asked to reason
 * where this application could have simply told it the answer.
 *
 * <p>The screen said 82% of the week done, two runs of three, 11,9 of 15,0 km, and a 5 km run written
 * down for the coming Sunday. The headline read <i>"Sei indietro con la corsa e devi recuperare"</i>
 * and went on to suggest adding a fourth run — in the same paragraph as a caution about shin pain and
 * under a readiness figure of 50 marked ATTENZIONE. Underneath, the gym card was on its fourth day of
 * <i>"hai lasciato incompleta la sessione B dell'11 agosto, 0 di 15 serie"</i>.
 *
 * <p>Every figure quoted was correct. What was wrong was everything they were made to mean:
 *
 * <ul>
 *   <li>5 km booked against 3,1 km owed is not being behind. The prompt already said a future session
 *       is not arrears; it left the subtraction and the comparison to the model, in prose, while it
 *       wrote advice. That arithmetic now happens here and only the conclusion is handed over.</li>
 *   <li>Warning about an injury and asking for extra volume are two coaches arguing. One comment, one
 *       direction — a rule, because no amount of context prevents a contradiction inside one answer.</li>
 *   <li>A schedule opened and closed with zero sets logged is a false start, not training and not a
 *       debt; and nobody goes back to finish a workout from three days ago.</li>
 * </ul>
 */
class CoachCoherenceTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/koraei/service/DashboardCommentService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    /**
     * The subtraction is done here, and the verdict travels with it.
     *
     * <p>Both outcomes are pinned, because only having one of them would be worse than having
     * neither: a prompt that can say "on track" and never "behind" is a prompt that has stopped
     * reading the week.
     */
    @Test
    @DisplayName("the prompt states whether the booked sessions cover what the week still owes")
    void theArithmeticIsDoneForTheCoach() throws IOException {
        String source = source();

        assertThat(source).contains("private void appendPlanCoverage(");
        assertThat(source)
                .as("the question, asked in the prompt in so many words")
                .contains("DOES THE PLAN ALREADY COVER WHAT THE WEEK STILL OWES?");
        assertThat(source)
                .as("covered: on track, and no extra session on top of a plan that already meets it")
                .contains("THE ATHLETE IS ON TRACK")
                .contains("do not propose a session on top of the plan");
        assertThat(source)
                .as("not covered: that gap, and only that, is what behind means")
                .contains("NOT COVERED above is the only thing that is");
    }

    /** Only what is dated on or before Sunday can pay for this week's target. */
    @Test
    @DisplayName("sessions booked after Sunday do not count towards this week")
    void nextWeekDoesNotPayForThisWeek() throws IOException {
        assertThat(source())
                .contains("today.with(java.time.DayOfWeek.SUNDAY)")
                .contains("!session.plannedOn().isAfter(endOfWeek)");
    }

    /**
     * A distance nobody wrote down cannot be counted as covering kilometres, and the prompt says so —
     * otherwise "covered" could rest on a zero the athlete never entered.
     */
    @Test
    @DisplayName("a booked session with no distance is counted as zero, and said to be")
    void theBookedFigureIsTheFloor() throws IOException {
        assertThat(source()).contains("counted as 0 km above");
    }

    /**
     * Caution and push may not appear in the same comment.
     *
     * <p>This used to check two rule sets. There was a second one, for answering a question typed
     * into a fold under a box; those folds and their endpoint are gone, so there is one set of
     * rules left and one place for this to be wrong.
     */
    @Test
    @DisplayName("the coach may not warn about an injury and ask for more training at once")
    void oneCommentOneDirection() throws IOException {
        String source = source();

        assertThat(source).contains("ONE COMMENT, ONE DIRECTION");
        assertThat(source)
                .as("and it names what may not follow a caution")
                .contains("no extra session, no more volume, no harder day");
    }

    /** And "behind" is a word with arithmetic behind it, not a mood. */
    @Test
    @DisplayName("behind is defined, and defined as arithmetic")
    void behindIsArithmetic() throws IOException {
        assertThat(source()).contains("\"BEHIND\" IS ARITHMETIC, NOT A MOOD");
    }

    /**
     * The gym card, on both counts.
     *
     * <p>Zero sets logged means the session never happened, so it is not in the prompt at all — the
     * only reliable way to stop a model commenting on something. And a genuinely half-done session
     * stops being an open task after two days.
     */
    @Test
    @DisplayName("a schedule opened and never trained is left out, and an old one is closed history")
    void staleGymSessionsStopBeingTheSubject() throws IOException {
        String source = source();

        assertThat(source)
                .as("false starts never reach the prompt")
                .contains(".filter(session -> session.completedSets() > 0)");
        assertThat(source).contains("STALE_SESSION_DAYS");
        assertThat(source)
                .contains("daysAgo <= STALE_SESSION_DAYS")
                .contains("CLOSED HISTORY: never tell them to finish");
        assertThat(DashboardCommentService.STALE_SESSION_DAYS)
                .as("two days: after that the next gym session is a new one")
                .isEqualTo(2);
    }

    /**
     * The week is Monday to Sunday, said to the coach in those words.
     *
     * <p>Reported as a "NO!": the advice kept describing a week that started seven days ago. The
     * rolling window is real and is needed, but it belongs to one figure - the acute load ratio - and
     * calling it "your week" is what made a nearly-finished week read as a shortfall.
     */
    @Test
    @DisplayName("the calendar week is named, and the rolling window is not called a week")
    void oneWeekAndItStartsOnMonday() throws IOException {
        String source = source();

        assertThat(source)
                .as("the boundary, in the block that names the two windows")
                .contains("THE WEEK IS MONDAY TO SUNDAY");
        assertThat(source)
                .as("and the rolling seven days are marked as what they are, not as a week")
                .contains("NEVER SPEAK TO THE ATHLETE ABOUT THE ROLLING WINDOW AS IF IT WERE THEIR")
                .contains("They are a physiological measure, not a week.");
        // The same sentence again where the week's position is written, because three surfaces read
        // it and a rule stated in one prompt is not a rule the other two follow.
        assertThat(Files.readString(
                        Path.of("src/main/java/app/koraei/service/TrainingWeekPosition.java"),
                        StandardCharsets.UTF_8))
                .contains("THE WEEK RUNS MONDAY TO SUNDAY")
                .contains("never measure a week as ");
    }

    /**
     * The verdict about "behind" reaches the prompt even when nothing is booked.
     *
     * <p>Found by reading what actually left the process, not the source: the coverage arithmetic was
     * behind an early return that fired whenever the athlete had no session written down and none
     * missed. That is the one athlete most likely to be told they are behind, and the block that
     * decides whether the word is allowed was the only thing that return skipped - the two blocks
     * after it are each guarded already.
     *
     * <p>Pinned by absence, which is the only way to pin a return that is not there: the empty case
     * appends its sentence and falls through.
     */
    @Test
    @DisplayName("an athlete with nothing booked still gets the coverage verdict")
    void theCoverageVerdictIsNotSkipped() throws IOException {
        String source = source();
        int empty = source.indexOf("if (ahead.isEmpty() && missed.isEmpty()) {");
        String block = source.substring(empty, source.indexOf("if (!ahead.isEmpty())", empty));

        assertThat(empty).isPositive();
        assertThat(block)
                .as("no early return: appendPlanCoverage at the foot of the method has to run")
                .doesNotContain("return;");
        assertThat(source)
                .as("and the weekend note is appended after either verdict, met or outstanding")
                .contains("appendWeekEnding(text, today);")
                .contains("THE WEEK IS ENDING");
    }
}
