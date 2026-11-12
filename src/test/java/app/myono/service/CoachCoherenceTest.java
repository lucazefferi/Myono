package app.myono.service;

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
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    /**
     * The subtraction is done here, and the verdict travels with it — in three states, not two.
     *
     * <p>All three are pinned, because any one of them missing is a different wrong answer. Without
     * "on track" the prompt complains about a week that is fully booked. Without "behind" it has
     * stopped reading the week at all. And without the middle one — nothing booked, but the days to
     * do it in are still there — it calls a Monday morning late, which is what was reported:
     * <i>"come faccio ad essere in ritardo alla corsa se è lunedì"</i>, from somebody who had trained
     * that morning, on day one of seven.
     */
    @Test
    @DisplayName("the prompt states whether what is left is covered, unplanned, or genuinely late")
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
                .as("unplanned but it still fits: not late, and the word is forbidden outright")
                .contains("THE ATHLETE IS NOT BEHIND AND YOU MAY NOT SAY THEY ARE")
                .contains("NOT YET PLANNED");
        assertThat(source)
                .as("and it says what IS booked, because \"nothing booked\" was false and read as "
                        + "evidence of sessions missed")
                .contains("Part of it IS already booked")
                .doesNotContain("discipline(s) have nothing booked");
        assertThat(source)
                .as("and behind, which is what it means when it does not fit in the days left")
                .contains("does not fit. THIS is the one case where the")
                .contains("athlete is genuinely behind");
    }

    /**
     * The week arrives as a calendar, not as four lists to reassemble.
     *
     * <p>Reported with two screenshots side by side. On a Tuesday whose plan was a run, with Monday's
     * gym and walk both done, the card wrote <i>"considerando che hai già saltato le sessioni di
     * corsa"</i>. Nothing had been skipped. The context was all there and in pieces — today's
     * sessions, the days ahead, the missed ones, the weekly totals — and rebuilding a calendar out of
     * those is work the model did badly, reading "0 of 3 runs" as three runs missed.
     *
     * <p>It gets the strip itself now, from the same object that draws it on screen, so the card and
     * the coach cannot contradict each other in front of the athlete.
     */
    @Test
    @DisplayName("the coach is given the week day by day, with what was skipped as a closed list")
    void theCoachIsGivenTheWeekAsACalendar() throws IOException {
        String source = source();

        assertThat(source).contains("private void appendWeekTable(");
        assertThat(source)
                .as("built from the strip the athlete is looking at, not from a second query")
                .contains("planned.thisWeek(userId)");
        assertThat(source).contains("THE WEEK, DAY BY DAY");
        assertThat(source)
                .as("every day carries what became of it")
                .contains("-> DONE")
                .contains("-> SKIPPED")
                .contains("-> STILL TO COME");
        assertThat(source)
                .as("and when the list is empty it says so, because the gap was being filled in")
                .contains("NOTHING HAS BEEN SKIPPED THIS WEEK")
                .contains("this list is the complete one");
        assertThat(source)
                .as("a day still to come is not a shortfall")
                .contains("It is not skipped, not late and");
        assertThat(source)
                .as("and the rules point at the table rather than at the totals")
                .contains("READ THE WEEK TABLE BEFORE ANYTHING ELSE")
                .contains("\"SKIPPED\" IS A LIST, NOT AN IMPRESSION");
    }

    /**
     * Which day of the week it is reaches the coach as a fact, not as a percentage to interpret.
     *
     * <p>This is the input the whole "am I late" judgement rests on, and it was not in the prompt at
     * all: the coach saw "0 of 25 km" with no idea whether that was Monday or Saturday.
     */
    @Test
    @DisplayName("the prompt says which day of seven it is and how many are left")
    void theCoachIsToldWhereInTheWeekItIs() throws IOException {
        String source = source();

        assertThat(source).contains("WHERE THIS WEEK HAS GOT TO");
        assertThat(source).contains("TrainingWeek.dayNumber(today)");
        assertThat(source)
                .as("and the days left, which is the denominator of \"does it still fit\"")
                .contains("week.daysLeft(today)")
                .contains("day(s) left including today");
        assertThat(source)
                .as("the rules forbid the word before that section has been read")
                .contains("A WEEK THAT HAS BARELY STARTED CANNOT BE LATE")
                .contains("MISSING IS NOT LATE");
    }

    /**
     * Solo quello che cade entro domenica può pagare il bersaglio di questa settimana.
     *
     * <p>La garanzia è cambiata, ed è più forte di prima. Questo test fissava il filtro scritto a
     * mano — {@code !session.plannedOn().isAfter(endOfWeek)} — cioè difendeva che qualcuno si fosse
     * <em>ricordato</em> di filtrare. Si ricordava un lettore su quattro, e gli altri tre hanno
     * prodotto <i>"le sedute di lunedì prossimo da coprire entro oggi"</i>.
     *
     * <p>Adesso la settimana sta nel tipo: {@code weekAhead()} restituisce {@link
     * app.myono.dto.OpenSessions}, che non ha nessun accessore capace di restituire tutte e due le
     * settimane per distrazione. Chiedere {@code thisWeek()} è l'unico modo di ottenere le sedute di
     * questa settimana, e dimenticarsi di dividere non compila.
     *
     * <p>Quindi il test non cerca più un filtro: cerca che questo punto chieda per nome la settimana
     * che gli serve. Se qualcuno domani ci rimettesse {@code all()}, fallirebbe.
     */
    @Test
    @DisplayName("solo le sedute di questa settimana pagano il bersaglio di questa settimana")
    void nextWeekDoesNotPayForThisWeek() throws IOException {
        String source = source();

        assertThat(source)
                .as("chiesto per nome al tipo, non filtrato a mano sperando di ricordarsene")
                .contains("planned.weekAhead(userId).thisWeek()");
        assertThat(source)
                .as("e non tutte e due le settimane, che e' il difetto riferito")
                .doesNotContain("planned.weekAhead(userId).all().stream()");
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
                .as("the boundary, in the block that names the four readings")
                .contains("THE WEEK IS MONDAY TO SUNDAY");
        assertThat(source)
                .as("and the rolling seven days are marked as what they are, not as a week")
                .contains("NEVER SPEAK TO THE ATHLETE ABOUT THE ROLLING WINDOW AS IF IT WERE THEIR")
                .contains("A physiological measure,")
                .contains(" not a week: never count a workout from before Monday towards this week.");
        // The same sentence again where the week's position is written, because three surfaces read
        // it and a rule stated in one prompt is not a rule the other two follow.
        assertThat(Files.readString(
                        Path.of("src/main/java/app/myono/service/TrainingWeekPosition.java"),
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
        String block = source.substring(empty, source.indexOf("if (!aheadNextWeek.isEmpty())", empty));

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
