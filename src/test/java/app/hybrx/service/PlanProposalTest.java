package app.hybrx.service;

import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.model.PlanProposal;
import app.hybrx.model.PlanProposalSession;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.SportType;

/**
 * A week of training proposed by the coach, and everything that stops a bad one reaching an athlete.
 *
 * <p>This is the only feature in the application where being wrong is <em>followed</em>. Advice that
 * misreads a figure is a sentence somebody disagrees with; a plan that steps the load up is a
 * fortnight of somebody's training. So the reply is treated as untrusted input in the strict sense —
 * every session checked against the athlete's own disciplines, the calendar week being planned and
 * the same bounds the hand-written form enforces.
 *
 * <p><b>Dropped, never repaired.</b> A model answering with a 400 km Tuesday is malfunctioning, and
 * clamping that to 500-is-the-maximum-so-fine would be this application inventing a session and
 * attributing it to the coach. The parser is tested through directly, because everything worth
 * knowing about it is what it does with a bad reply, and a mocked model would only test the mock.
 */
class PlanProposalTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/PlanProposalService.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V38__proposed_week.sql");
    private static final Path AGENDA =
            Path.of("src/main/resources/templates/training/weekly.html");

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 13);

    /** Running with a distance target, lifting counted in sessions. Nothing else is allowed. */
    private static final List<AthleteDiscipline> DECLARED = List.of(
            new AthleteDiscipline(SportType.RUNNING, new BigDecimal("40"), null),
            new AthleteDiscipline(SportType.STRENGTH, null, 3));

    /**
     * Everything null but the JSON mapper.
     *
     * <p>{@link PlanProposalService#parse} is the whole subject of this class and it touches nothing
     * else: no repository, no provider, no clock. Passing nulls says so more clearly than a dozen
     * mocks that are never called, and a null dereference here would be a test failure naming the
     * exact collaborator that crept into the parser.
     */
    private final PlanProposalService service = new PlanProposalService(
            null, null, null, null, null, null, null, null, null, null, null,
            new ObjectMapper(), new CoachTopicPolicy(), SecondChecks.off(), mock(AthletePortrait.class),
            mock(PlanBookService.class));

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private PlanProposal parse(String reply) {
        return service.parse(ATHLETE, reply, DECLARED, List.of(), TODAY);
    }

    /**
     * Hyrox on its own is running and weights, not nothing.
     *
     * <p>CrossFit, Hyrox and obstacle racing are goals rather than disciplines — no watch records a
     * Hyrox — so an athlete who has ticked one and declared no discipline reaches this parser with an
     * empty allowed set, and every session the coach proposed is dropped. They would have spent an
     * interaction to be told the week was unusable, for training they had declared.
     */
    @Test
    @DisplayName("a race goal with no declared discipline still allows running and the gym")
    void aRaceGoalMeansRunningAndTheGym() {
        // Gli stessi giorni degli altri casi: TODAY e' il 13 agosto, quindi questi cadono nella
        // settimana che il coach sta programmando.
        String week = """
                {"rationale":"x","sessions":[
                  {"day":"2026-08-14","sport":"RUNNING","km":6},
                  {"day":"2026-08-15","sport":"STRENGTH","minutes":50},
                  {"day":"2026-08-16","sport":"SWIMMING","km":1}
                ]}""";

        assertThat(service.parse(ATHLETE, week, List.of(), List.of(), TODAY))
                .as("nothing declared and no race goal: there is nothing the coach may propose")
                .satisfies(proposal -> assertThat(proposal.getSessions()).isEmpty());

        PlanProposal forHyrox =
                service.parse(ATHLETE, week, List.of(), List.of(AthleteGoal.HYROX), TODAY);
        assertThat(forHyrox.getSessions())
                .as("running and the gym come in; the swim is still not theirs")
                .hasSize(2)
                .extracting(session -> session.getSport().name())
                .containsExactly("RUNNING", "STRENGTH");
    }

    // ---------- a good reply ----------

    @Test
    @DisplayName("a well-formed week is kept whole, in the order it was proposed")
    void aGoodWeekIsKept() {
        PlanProposal proposal = parse("""
                {"rationale":"Sei a tre settimane dalla gara.","sessions":[
                  {"day":"2026-08-14","time":null,"sport":"RUNNING","km":8,"minutes":null,
                   "note":"facile"},
                  {"day":"2026-08-16","time":"18:30","sport":"STRENGTH","km":null,"minutes":60,
                   "note":"gambe"}
                ]}""");

        assertThat(proposal.getRationale()).isEqualTo("Sei a tre settimane dalla gara.");
        assertThat(proposal.getSessions()).hasSize(2);

        PlanProposalSession run = proposal.getSessions().get(0);
        assertThat(run.getSport()).isEqualTo(SportType.RUNNING);
        assertThat(run.getPlannedOn()).isEqualTo(LocalDate.of(2026, 8, 14));
        assertThat(run.getDistanceKm()).isEqualByComparingTo("8.0");
        assertThat(run.getPlannedAt()).as("null means null, not midnight").isNull();
        assertThat(run.getNote()).isEqualTo("facile");

        assertThat(proposal.getSessions().get(1).getDurationMin()).isEqualTo((short) 60);
        assertThat(proposal.getSessions().get(1).getPlannedAt())
                .isEqualTo(java.time.LocalTime.of(18, 30));
    }

    /** Fenced JSON is what a model returns about a third of the time. */
    @Test
    @DisplayName("a reply wrapped in a code fence is still read")
    void codeFencesAreStripped() {
        PlanProposal proposal = parse("""
                ```json
                {"rationale":"x","sessions":[{"day":"2026-08-14","sport":"RUNNING","km":6}]}
                ```""");

        assertThat(proposal.getSessions()).hasSize(1);
    }

    // ---------- what is refused ----------

    /**
     * A discipline the athlete does not train is not a session they can do.
     *
     * <p>The athlete declares what they train, and that list is the whole of what the plan may
     * contain. Proposing swimming to somebody with no pool is at best a line to reject and at worst
     * a week they try to follow.
     */
    @Test
    @DisplayName("a discipline the athlete has not declared is dropped")
    void anUndeclaredDisciplineIsDropped() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-08-14","sport":"SWIMMING","minutes":45},
                  {"day":"2026-08-15","sport":"RUNNING","km":6}
                ]}""");

        assertThat(proposal.getSessions()).hasSize(1);
        assertThat(proposal.getSessions().get(0).getSport()).isEqualTo(SportType.RUNNING);
    }

    /**
     * The window is the calendar week, and a date outside it is a session nobody will ever resolve.
     *
     * <p>One week is the whole design: a longer block is wrong from the first session that is missed
     * and nothing recomputes it. A reply that quietly plans into October is that failure arriving
     * anyway.
     *
     * <p>Which week, though, is the thing that was got wrong and reported as a "NO!". It used to be
     * the seven days from tomorrow, so a plan asked for on a Thursday ran to the following Thursday
     * — across the Sunday in the middle, into a week the athlete had not finished and out the far
     * side of the one after. Today is Thursday the 13th here, so the week being planned is Friday
     * the 14th to Sunday the 16th and nothing else is.
     */
    @Test
    @DisplayName("a day outside this calendar week is dropped")
    void datesOutsideTheWindowAreDropped() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-08-12","sport":"RUNNING","km":6},
                  {"day":"2026-10-01","sport":"RUNNING","km":6},
                  {"day":"2026-08-13","sport":"RUNNING","km":6},
                  {"day":"2026-08-14","sport":"RUNNING","km":6},
                  {"day":"2026-08-16","sport":"RUNNING","km":6},
                  {"day":"2026-08-17","sport":"RUNNING","km":6}
                ]}""");

        // Every edge on purpose. The 14th is the first day of the window and the 16th is Sunday, the
        // last; the 13th is today, which is not planned into; the 17th is next Monday, which belongs
        // to a week nobody asked about; the 12th and October were never close.
        assertThat(proposal.getSessions()).hasSize(2);
        assertThat(proposal.getSessions()).allSatisfy(session ->
                assertThat(session.getPlannedOn())
                        .isBetween(LocalDate.of(2026, 8, 14), LocalDate.of(2026, 8, 16)));
    }

    /**
     * And at the weekend it is next week that gets planned, not the day and a half that is left.
     *
     * <p>Davide, on a Saturday: "deve programmare la nuova settimana a partire da lunedì". A week
     * asked for on the Saturday means Monday to Sunday — proposing training for the Sunday that is
     * left is not a week, and it writes over the end of one the athlete has all but closed.
     */
    @Test
    @DisplayName("asked at the weekend, it plans Monday to Sunday of next week")
    void theWeekendPlansTheWeekAhead() {
        LocalDate saturday = LocalDate.of(2026, 8, 15);
        PlanProposal proposal = service.parse(ATHLETE, """
                {"rationale":"x","sessions":[
                  {"day":"2026-08-16","sport":"RUNNING","km":6},
                  {"day":"2026-08-17","sport":"RUNNING","km":6},
                  {"day":"2026-08-23","sport":"RUNNING","km":6},
                  {"day":"2026-08-24","sport":"RUNNING","km":6}
                ]}""", DECLARED, List.of(), saturday);

        // Monday the 17th to Sunday the 23rd. Tomorrow (the 16th, the last day of this week) is out,
        // and so is the 24th, which is the Monday after.
        assertThat(proposal.getSessions()).hasSize(2);
        assertThat(proposal.getSessions()).allSatisfy(session ->
                assertThat(session.getPlannedOn())
                        .isBetween(LocalDate.of(2026, 8, 17), LocalDate.of(2026, 8, 23)));
    }

    /**
     * The week being planned starts from nothing, and the week that is ending stays where it is.
     *
     * <p>Reported by Davide with a screenshot, and it is a fault this class introduced when the
     * planner moved to the calendar week. He runs three times and lifts twice; asked on the Saturday
     * for the week ahead, he was given one 3.1 km run and one gym session, and the run's note said
     * "per completare l'obiettivo settimanale di corsa". His answer names the fix exactly: "la
     * programmazione deve partire da una settimana obiettivo vergine".
     *
     * <p>The cause was one figure meaning two things. "What this week still owes" is a ceiling while
     * the rest of this week is being planned; once the planner moved to next week it became a report
     * on a week that was closing — and rule 4b went on calling it the ceiling, so a remainder of
     * 3.1 km became the whole of the next week's running.
     *
     * <p>Three separate things had to be true to stop it, and each is asserted on its own because
     * each failed on its own: the quota is the athlete's whole weekly target, the report is worded so
     * it cannot be read as work to schedule, and the rule points at the quota rather than at the
     * report.
     */
    @Test
    @DisplayName("next week is planned from the whole weekly target, not from what this week owes")
    void nextWeekStartsFromZero() throws IOException {
        String source = read(SERVICE);

        assertThat(source)
                .as("its own block, its own heading, and the athlete's real target in it")
                .contains("THE QUOTA FOR NEXT WEEK")
                .contains("it is a FULL WEEK starting from nothing")
                .contains("discipline.weeklySessions()).append(\" session(s)\")");
        assertThat(source)
                .as("a floor as well as a ceiling: one run for a three-run athlete broke no ceiling")
                .contains("PLAN THE WHOLE OF IT, not a part of it")
                .contains("is not their week");
        assertThat(source)
                .as("and the closing week's shortfall is a report, never a list of work")
                .contains("THIS IS A REPORT, NOT WORK TO")
                .contains("finished the week ")
                .contains("NOTHING IS CARRIED OVER");
    }

    /**
     * And the rule reads the quota rather than the report.
     *
     * <p>The wording of a block can be perfect and still be ignored if a numbered rule points
     * somewhere else, which is what happened: the block changed meaning and 4b did not.
     */
    @Test
    @DisplayName("the rules name the quota, and bind it to the week being planned")
    void theRulesPointAtTheQuota() throws IOException {
        String source = read(SERVICE);

        assertThat(source).contains("PLAN THE QUOTA YOU ARE GIVEN, ALL OF IT AND NO MORE THAN IT");
        assertThat(source).contains("THE QUOTA IS FOR THE WEEK YOU ARE PLANNING AND FOR NO OTHER");
        assertThat(source)
                .as("naming the sentence that gave the mistake away on screen")
                .contains("to complete the weekly running\n                   target");
    }

    /**
     * Sessions are placed across the week rather than in the order they were thought of.
     *
     * <p>The other half of Davide's screenshot: everything on the Monday and the Tuesday, then five
     * empty days. Nothing in the prompt had ever asked for spacing — rest was required as a count of
     * days and a count is satisfied by five days in a row at the end.
     */
    @Test
    @DisplayName("there is a rule about spacing, not only about how many rest days")
    void sessionsAreSpreadOut() throws IOException {
        String source = read(SERVICE);

        assertThat(source).contains("SPREAD THE SESSIONS ACROSS THE WEEK");
        assertThat(source)
                .as("the rest has to fall between the sessions, not all at the end")
                .contains("rest days fall BETWEEN the sessions");
        assertThat(source)
                .as("named with the shape it produced")
                .contains("Monday, Tuesday, then five days off");
    }

    /**
     * What his weeks actually look like, counted rather than left to be inferred.
     *
     * <p>Davide asked the planner to "valutare andamenti settimane passate". The flat list of
     * workouts could not support that: told eleven dates, a model has to group them into calendar
     * weeks and count per discipline before a pattern exists, and grouping and counting is exactly
     * what it gets wrong. Every other figure in this prompt is computed in Java for that reason.
     */
    @Test
    @DisplayName("the athlete's usual week is counted for the coach, week by week")
    void theWeeklyPatternIsCounted() throws IOException {
        String source = read(SERVICE);

        assertThat(source).contains("WHAT THEIR WEEKS ACTUALLY LOOK LIKE, counted per calendar week");
        assertThat(source)
                .as("grouped on the shared Monday, not on a second definition of a week")
                .contains("TrainingWeek.containing(day).monday()");
        assertThat(source)
                .as("the week in progress is labelled, or a Tuesday reads as a collapse in training")
                .contains("(THIS WEEK, still in progress)");
        assertThat(PlanProposalService.PATTERN_WEEKS)
                .as("four: the shortest span in which a habit is distinguishable from a coincidence")
                .isEqualTo(4);
    }

    /**
     * An impossible figure takes the whole session with it.
     *
     * <p>Never clamped: 900 km rounded down to 500-is-the-maximum would be this application
     * inventing a session. And not kept without the figure either, which was the first version and
     * is worse than it sounds — a run seen on screen at the live application as "Corsa" with nothing
     * beside it, when what the coach actually proposed was 900 kilometres. Quietly removing the
     * impossible part presents the athlete with a session nobody suggested.
     */
    @Test
    @DisplayName("a figure outside the bounds takes its session with it")
    void impossibleFiguresAreDropped() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-08-14","sport":"RUNNING","km":900},
                  {"day":"2026-08-15","sport":"STRENGTH","minutes":5000},
                  {"day":"2026-08-16","sport":"RUNNING","km":10}
                ]}""");

        assertThat(proposal.getSessions()).hasSize(1);
        assertThat(proposal.getSessions().get(0).getDistanceKm()).isEqualByComparingTo("10.0");
    }

    /**
     * A session with no figure at all is a real plan and is kept.
     *
     * <p>The distinction the rule above turns on: "Thursday, legs" is something a coach says and an
     * athlete follows. Refusing it because it carries no number would throw away half of what a gym
     * week looks like.
     */
    @Test
    @DisplayName("a session that never claimed a figure is kept")
    void aFigurelessSessionIsKept() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-08-14","sport":"STRENGTH","note":"gambe"}
                ]}""");

        assertThat(proposal.getSessions()).hasSize(1);
        assertThat(proposal.getSessions().get(0).getDistanceKm()).isNull();
        assertThat(proposal.getSessions().get(0).getDurationMin()).isNull();
    }

    /** A malformed hour costs the hour, not the session: the day is the part that matters. */
    @Test
    @DisplayName("an unreadable time leaves the session timeless")
    void aBadTimeIsDroppedNotTheSession() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-08-14","time":"la sera","sport":"RUNNING","km":6}
                ]}""");

        assertThat(proposal.getSessions()).hasSize(1);
        assertThat(proposal.getSessions().get(0).getPlannedAt()).isNull();
    }

    /**
     * A reply with fifty sessions is a malfunction, not a training week.
     *
     * <p>Ten in seven days is already more than anybody trains, so the ceiling never touches a real
     * proposal. What it stops is a page of lines the athlete has to read and reject one at a time.
     */
    @Test
    @DisplayName("a reply is capped at ten sessions")
    void tooManySessionsAreCapped() {
        StringBuilder many = new StringBuilder("{\"rationale\":\"x\",\"sessions\":[");
        for (int i = 0; i < 40; i++) {
            many.append(i == 0 ? "" : ",")
                    .append("{\"day\":\"2026-08-14\",\"sport\":\"RUNNING\",\"km\":6}");
        }
        many.append("]}");

        assertThat(parse(many.toString()).getSessions()).hasSize(10);
    }

    /** Prose instead of JSON is a failure with an answer, not an exception. */
    @Test
    @DisplayName("a reply that is not JSON produces nothing at all")
    void proseIsNotAPlan() {
        assertThat(parse("Certo! Ecco la tua settimana: lunedì corsa facile...")).isNull();
        assertThat(parse("")).isNull();
        assertThat(parse(null)).isNull();
    }

    /** And a well-formed reply whose every session is refused proposes nothing. */
    @Test
    @DisplayName("a reply with no usable session leaves the athlete with no proposal")
    void aWeekOfRefusedSessionsIsNoWeek() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-12-01","sport":"SWIMMING","km":3}
                ]}""");

        assertThat(proposal.getSessions())
                .as("the service treats an empty proposal as nothing to show")
                .isEmpty();
        assertThat(readSource())
                .contains("proposal.getSessions().isEmpty()")
                .contains("planned.propose.error.notUsable");
    }

    // ---------- the guarantees around it ----------

    /**
     * Nothing reaches the athlete's plan without them.
     *
     * <p>The reason the proposal has a table of its own rather than a status on
     * {@code planned_sessions}: that table's meaning is "the athlete said they would do this", which
     * is what lets the coach name a day at all. A machine-written row behind a flag would need every
     * read in the application to remember to exclude it, and the first one that forgot would have
     * the coach treating a suggestion as a commitment.
     */
    @Test
    @DisplayName("a proposal lives in its own table until it is accepted")
    void aProposalIsNotAPlan() throws IOException {
        assertThat(read(MIGRATION))
                .contains("CREATE TABLE plan_proposals")
                .contains("CREATE TABLE plan_proposal_sessions");
        assertThat(read(SERVICE))
                .as("accepting copies only what was ticked, then clears the proposal")
                .contains("if (!kept.contains(session.getId())) {")
                .contains("proposals.deleteByUserId(userId);");
    }

    /** One proposal per athlete: a second week beside the first is a decision nobody asked for. */
    @Test
    @DisplayName("asking again replaces the week on screen rather than adding to it")
    void oneProposalAtATime() throws IOException {
        assertThat(read(MIGRATION)).contains("CONSTRAINT uq_plan_proposal_user UNIQUE (user_id)");
        assertThat(read(SERVICE))
                .as("the service delegates replacement to the atomic repository operation")
                .contains("proposals.replaceForUser(userId, proposal);");
    }

    /**
     * The athlete pays for it, because they asked for it.
     *
     * <p>Charged to their own daily allowance rather than the separate advice budget: that one is
     * for work nobody requested, and spending it here would let a button empty the allowance the
     * unprompted advice runs on.
     */
    @Test
    @DisplayName("proposing a week costs one of the athlete's own interactions")
    void itCostsAnInteraction() throws IOException {
        String service = read(SERVICE);

        assertThat(service).contains("budget.checkAllowance(userId)");
        assertThat(service).contains("budget.reserve(userId, \"training-plan\")");
        assertThat(service)
                .as("not the advice allowance, which is for work the athlete did not ask for")
                .doesNotContain("adviceAllowance");
        assertThat(read(AGENDA))
                .as("and the button says so, because one that quietly bills you is one people stop"
                        + " pressing")
                .contains("planned.propose.cost");
    }

    /**
     * The three rules that keep a generated week safe are in the prompt, in order.
     *
     * <p>Every one of them is also enforced in Java where it can be — the disciplines and the window
     * are checked above. The load ramp cannot be, which is precisely why it is stated as strongly as
     * it is and why the athlete confirms every session.
     */
    @Test
    @DisplayName("the prompt puts the athlete's notes above everything, and refuses to ramp the load")
    void thePromptCarriesTheGuardrails() throws IOException {
        String service = read(SERVICE);

        assertThat(service).contains("THEIR NOTES BEAT EVERYTHING");
        assertThat(service)
                .as("named, because working around an injury is the failure mode with a cost")
                .contains("A week that\n                   ignores a dislocated collarbone");
        assertThat(service).contains("DO NOT STEP UP THE LOAD");
        assertThat(service).contains("ONLY THE DISCIPLINES THEY TRAIN");
        assertThat(service)
                .as("rest is planned, not left over")
                .contains("REST IS A DECISION");
        assertThat(service)
                .as("and no hour nobody chose, the same rule the hand-written form follows")
                .contains("NO TIME OF DAY unless you have a reason");
    }

    /**
     * Everything the athlete asked for is in the request.
     *
     * <p>Their goals, their notes, everything they have actually trained from every source, and the
     * rest they have had. Rest is the one a list of workouts hides — a model reading four
     * consecutive days has to notice the absence of the fifth, and it reliably does not — so the
     * days off are counted and handed over as a fact.
     */
    @Test
    @DisplayName("goals, notes, synced training and rest all reach the request")
    void theContextCarriesWhatItMustConsider() throws IOException {
        String service = read(SERVICE);

        assertThat(service).contains("WHAT THEY ARE TRAINING FOR");
        // Le note, gli infortuni e il resto del ritratto arrivano da AthletePortrait (03/10), che
        // EveryPlanWriterSeesTheWholePortraitTest tiene fermo sui suoi pezzi.
        assertThat(service).contains("portrait.appendTo(text, userId, today, zone, AthletePortrait.For.WEEK)");
        assertThat(service)
                .as("every source: the app, Strava, whatever a watch sent")
                .contains("every source, the app and everything synced");
        assertThat(service).contains("REST — as important as the training above");
        assertThat(service)
                .as("how long since each discipline, which is what decides hard or easy")
                .contains("- Last ");
        assertThat(service)
                .as("and the load ratio the rest of the application already computes")
                .contains("Their last seven days against their usual week");
        assertThat(service)
                .as("what they have already planned, so the week adds rather than duplicates")
                .contains("ALREADY IN THEIR PLAN");
    }

    // ---------- the two faults reported from production ----------

    /**
     * The week's remaining target is handed over, not left to be derived.
     *
     * <p>Reported live: the athlete had done one of their two strength sessions on the Monday, and
     * the coach proposed two more. Everything it needed was in the request — the target was stated
     * and Monday's session was in the fourteen-day list — but "how much of this week is left" had to
     * be worked out by grouping a flat list into calendar weeks and subtracting, and it was not.
     * A figure a model has to derive is a figure it gets wrong.
     *
     * <p>So the subtraction happens in Java, by the same service that draws it on the dashboard, and
     * it is stated as a ceiling: the failure was not misreading the number, it was proposing past it.
     */
    @Test
    @DisplayName("what the week still owes is counted here and given as a ceiling")
    void theWeeksRemainingTargetIsHandedOver() throws IOException {
        String service = read(SERVICE);

        assertThat(service).contains("WHAT THIS WEEK STILL OWES");
        assertThat(service)
                .as("already counted from their Monday, so nothing has to be inferred")
                // One contiguous fragment: this reads the source file, and the sentence there is
                // split across two string literals, so the joined form matches nothing.
                .contains("accounting for everything they have done so far this week");
        assertThat(service)
                .as("one definition of what the week owes, shared with the dashboard card")
                .contains("nextWorkout.forAthlete(userId,");
        assertThat(service)
                .as("stated as a limit, because the number was not the part that went wrong")
                .contains("THIS IS A CEILING, NOT A SUGGESTION")
                .contains("One session already done this week")
                .contains("means one fewer to plan");
    }

    /**
     * Rest days are computed from the sessions, so the claim cannot lie.
     *
     * <p>Reported live in the same proposal: the reasoning said it had allowed for rest days and the
     * week underneath had a session on all five days it covered. Prose cannot be checked, so it was
     * believed.
     *
     * <p>The card no longer takes the coach's word for it. The free days are derived from the
     * proposal's own sessions and shown as the rest days — and a week with none says so, in the
     * warning ink, directly under the paragraph claiming otherwise.
     */
    @Test
    @DisplayName("the rest days shown are the days with no session, derived not claimed")
    void restDaysAreDerivedFromTheSessions() throws IOException {
        String service = read(SERVICE);

        assertThat(service)
                .as("from the sessions themselves, never from a field in the reply")
                .contains("if (onThisDay.isEmpty())");
        assertThat(service)
                .as("over the days of the calendar week the proposal covers, and no others")
                .contains("TrainingWeek.Window window = TrainingWeek.planningWindow(today);")
                .contains("for (LocalDate day = window.from(); !day.isAfter(window.to());");
        assertThat(read(AGENDA))
                .as("and a week with no free day says so rather than staying silent")
                .contains("planned.propose.noRest");
        assertThat(service)
                .as("the prompt is told the display is derived, so filling every day is visible")
                .contains("LEAVE AT LEAST TWO\n                   DAYS WITH NO SESSION AT ALL")
                .contains("computed from the sessions you propose");
    }

    // ---------- rearranging the week before accepting it ----------

    /**
     * A proposed session can be moved to another day, and only the day changes.
     *
     * <p>Asked for as dragging one session onto another day. The alternative was asking for a whole
     * new week, which spends an AI interaction to move one session — so the week is rearranged
     * instead of regenerated. The athlete is reshaping what the coach suggested, which is also why
     * nothing but the date moves: a drag that quietly changed the distance would be a gesture with a
     * second effect nobody asked for.
     */
    @Test
    @DisplayName("moving a proposed session changes its day and nothing else")
    void aProposedSessionCanBeMoved() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-08-14","sport":"RUNNING","km":8,"note":"facile"}
                ]}""");
        PlanProposalSession session = proposal.getSessions().get(0);

        assertThat(proposal.moveSession(session.getId(), LocalDate.of(2026, 8, 15))).isTrue();
        assertThat(proposal.getSessions().get(0).getPlannedOn()).isEqualTo(LocalDate.of(2026, 8, 15));
        assertThat(proposal.getSessions().get(0).getDistanceKm())
                .as("the day moved; what the session is did not")
                .isEqualByComparingTo("8.0");
        assertThat(proposal.getSessions().get(0).getNote()).isEqualTo("facile");
    }

    /**
     * A session id from somebody else's proposal moves nothing.
     *
     * <p>And it needs no check of its own to be safe, which is the point of the shape: the proposal
     * is loaded by the athlete and the session is looked for <em>inside it</em>, so a foreign id is
     * simply not in the list. There is no lookup by session id anywhere in this feature, so there is
     * nothing anybody can forget to guard.
     */
    @Test
    @DisplayName("an id that is not in this proposal moves nothing")
    void aForeignSessionIdMovesNothing() throws IOException {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[{"day":"2026-08-14","sport":"RUNNING","km":8}]}""");

        assertThat(proposal.moveSession(UUID.randomUUID(), LocalDate.of(2026, 8, 15))).isFalse();
        assertThat(proposal.getSessions().get(0).getPlannedOn()).isEqualTo(LocalDate.of(2026, 8, 14));
        assertThat(read(SERVICE))
                .as("reached through the athlete's own proposal, never by session id")
                .contains("proposals.findByUserId(userId).orElse(null)")
                .contains("proposal.moveSession(sessionId, day)");
    }

    /**
     * A day outside the window is refused, wherever the request came from.
     *
     * <p>The drag can only drop onto a day drawn on the page, so this is about the request rather
     * than the gesture — and a request is a request whoever made it.
     */
    @Test
    @DisplayName("a session cannot be moved outside the week the proposal covers")
    void aMoveOutsideTheWindowIsRefused() throws IOException {
        assertThat(read(SERVICE))
                .contains("if (day == null || day.isBefore(today) || !windowFor(today).covers(day))");
    }

    /**
     * The week is drawn as seven day rows, which is what makes the drag possible at all.
     *
     * <p>A list of sessions has nothing to drop onto: the day an athlete wants to move a session to
     * is usually a day with nothing on it, and an empty day has to exist on the screen to be a
     * target. Seven rows also state rest without a sentence — an empty row is a rest day.
     */
    @Test
    @DisplayName("the proposal is drawn as seven day rows, empty ones included")
    void theWeekIsDrawnAsDayRows() throws IOException {
        String agenda = read(AGENDA);

        assertThat(agenda).contains("th:each=\"slot : ${proposal.days()}\"");
        assertThat(agenda)
                .as("the date on the row, so the script never computes one")
                .contains("th:attr=\"data-day=${slot.day()}\"");
        assertThat(read(SERVICE))
                .as("a row per day whether anything is on it or not")
                .contains("week.add(new ProposedDay(dayOfRow, onThisDay));");
    }

    /**
     * A drop sends nothing. The whole rearrangement travels in the accept.
     *
     * <p>The first version posted on every drop, and it was reported as slow — correctly: moving four
     * sessions was four page loads. It was also the wrong shape. Every one of those posts was
     * provisional, because the athlete is still deciding whether to keep the week at all, and the
     * form that says "do it" already existed.
     *
     * <p>So a drop rewrites one hidden field per session and moves the row on screen, and the days
     * arrive with the ticks in one post. Somebody with scripts off submits the days the coach
     * proposed, server-rendered and unchanged.
     */
    @Test
    @DisplayName("dragging sends nothing; the days arrive with the accept")
    void draggingSendsNothing() throws IOException {
        String agenda = read(AGENDA);
        String script = read(Path.of("src/main/resources/static/js/app.js"));

        assertThat(agenda)
                .as("one field per session, carrying the day it will be saved on")
                .contains("th:name=\"'day-' + ${suggested.id()}\"")
                .contains("th:value=\"${suggested.plannedOn()}\"");
        assertThat(script)
                .as("the drop moves the row and rewrites the field")
                .contains("target.appendChild(moving);")
                .contains("field.value = target.dataset.day;");
        // Scoped to the proposal's own module. The agenda one card down drags the same way and
        // submits on every drop, which is right there and wrong here: a booked session moved is a
        // decision, a proposed one is still being decided. Reading the whole file for "no submit
        // anywhere" stopped being a statement about the proposal the moment a second dragger
        // existed.
        String proposalModule = script.substring(
                script.indexOf("var week = document.querySelector('.proposal-week');"),
                script.indexOf("var week = document.querySelector('.agenda-week');"));
        assertThat(proposalModule)
                .as("and submits nothing: no form is posted from the proposal's drag at all")
                .doesNotContain("form.submit()")
                .doesNotContain("requestSubmit");
        assertThat(read(Path.of(
                "src/main/java/app/hybrx/controller/PlannedSessionController.java")))
                .as("the accept reads the days out of the same form as the ticks")
                .contains("proposals.accept(currentUserProvider.get().id(), keep, daysIn(fields))")
                .contains("name.startsWith(\"day-\")");
        assertThat(read(SERVICE))
                .as("a date from a browser, checked against the window like any other")
                .contains("asked.isBefore(today) || !windowFor(today).covers(asked)");
    }

    /**
     * And the rest line does not go stale between a drag and the submit.
     *
     * <p>Rest being computed rather than claimed is the whole point of that line, so a version of it
     * that stopped being true the moment somebody dragged something would undo it. The script
     * re-reads the rows — the same definition the server uses, applied to a screen the server has not
     * seen yet.
     */
    @Test
    @DisplayName("moving a session locally re-marks the rest days on screen")
    void restIsRetoldAfterADrag() throws IOException {
        String script = read(Path.of("src/main/resources/static/js/app.js"));

        assertThat(script).contains("function retellRest()");
        assertThat(script)
                .as("from the rows themselves, exactly as the server derives it")
                .contains("var empty = !day.querySelector('.proposal-item');")
                .contains("day.classList.toggle('proposal-day-rest', empty);");
        assertThat(read(Path.of("src/main/resources/static/css/app.css")))
                .as("the badge is in the markup on every row and shown by the class")
                .contains(".proposal-day:not(.proposal-day-rest) .proposal-day-free { display: none; }");
    }

    /**
     * And there is a way to move a session without dragging one.
     *
     * <p>Hidden by the script that makes the drag work, never by the stylesheet: with scripts
     * unavailable there is no drag either, and a control hidden in CSS would leave no way to move a
     * session at all. The same rule the tracker's redundant "Save note" button follows.
     */
    @Test
    @DisplayName("the by-hand mover exists, and is hidden only by the script")
    void thereIsAWayToMoveWithoutDragging() throws IOException {
        assertThat(read(AGENDA)).contains("class=\"proposal-move-by-hand\"");
        String script = read(Path.of("src/main/resources/static/js/app.js"));
        assertThat(script).contains("byHand.hidden = true;");
        assertThat(read(Path.of("src/main/resources/static/css/app.css")))
                .as("nothing in the stylesheet hides it")
                .doesNotContain(".proposal-move-by-hand { display: none");
    }

    /**
     * A session is a thing you move, never text you select.
     *
     * <p>Reported from a phone. Long-pressing the grip to start a drag made the browser begin its own
     * text-selection gesture instead: selection handles across the card and "Copia | Cerca con
     * Google" over the week. The drag ran underneath it, which made it worse than a failure — two
     * gestures at once, one of them nobody asked for.
     *
     * <p>Three defences, and all three are needed. {@code user-select: none} on the whole row rather
     * than only the grip, because the browser expands a selection from the touch point into the
     * nearest text. {@code -webkit-touch-callout: none}, which is what suppresses Safari's Copy menu
     * specifically and is not implied by the first. And no text inside the grip at all — the dots come
     * from a pseudo-element, whose content is not part of the document, so there is nothing under the
     * finger for a long press to latch onto.
     */
    @Test
    @DisplayName("a long press on a session selects nothing and opens no menu")
    void aSessionIsNotSelectableText() throws IOException {
        String css = read(Path.of("src/main/resources/static/css/app.css"));

        assertThat(css)
                .as("the whole row, not only the grip: selection expands into the nearest text")
                .contains(".proposal-item {\n  display: flex;\n  align-items: flex-start;\n"
                        + "  gap: 6px;\n  -webkit-user-select: none;\n  user-select: none;\n"
                        + "  -webkit-touch-callout: none;\n}");
        // Una regola sola con la presa della libreria delle schede: erano tre prese e la terza,
        // quella dell'agenda, non c'e' piu' - li' si trascina l'icona della seduta.
        assertThat(css)
                .as("the dots are drawn, so the grip holds no selectable text")
                .contains(".proposal-grip::before,\n.plan-grip::before { content: \"\\28FF\"; }");
        assertThat(read(AGENDA))
                .as("and the markup is empty, which is the half a stylesheet cannot enforce")
                .contains("th:attr=\"title=#{planned.propose.dragHint}\"></span>");
        assertThat(css)
                .as("and for the length of a drag, nothing anywhere is selectable")
                .contains("body.is-dragging-session,")
                .contains("body.is-dragging-session * {");

        String script = read(Path.of("src/main/resources/static/js/app.js"));
        assertThat(script)
                .contains("document.body.classList.add('is-dragging-session');")
                .contains("document.body.classList.remove('is-dragging-session');")
                .as("and a selection the browser had already begun is cleared")
                .contains("selection.removeAllRanges();");
    }

    /** Wrapped so the assertion above reads as one line; the checked exception is not the point. */
    private static String readSource() {
        try {
            return read(SERVICE);
        } catch (IOException unreadable) {
            throw new AssertionError(unreadable);
        }
    }
}
