package app.koraei.service;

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

import app.koraei.dto.AthleteDiscipline;
import app.koraei.model.PlanProposal;
import app.koraei.model.PlanProposalSession;
import app.koraei.model.SportType;

/**
 * A week of training proposed by the coach, and everything that stops a bad one reaching an athlete.
 *
 * <p>This is the only feature in the application where being wrong is <em>followed</em>. Advice that
 * misreads a figure is a sentence somebody disagrees with; a plan that steps the load up is a
 * fortnight of somebody's training. So the reply is treated as untrusted input in the strict sense —
 * every session checked against the athlete's own disciplines, the seven-day window and the same
 * bounds the hand-written form enforces.
 *
 * <p><b>Dropped, never repaired.</b> A model answering with a 400 km Tuesday is malfunctioning, and
 * clamping that to 500-is-the-maximum-so-fine would be this application inventing a session and
 * attributing it to the coach. The parser is tested through directly, because everything worth
 * knowing about it is what it does with a bad reply, and a mocked model would only test the mock.
 */
class PlanProposalTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/koraei/service/PlanProposalService.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V38__proposed_week.sql");
    private static final Path AGENDA =
            Path.of("src/main/resources/templates/training/planned.html");

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 13);

    /** Running with a distance target, lifting counted in sessions. Nothing else is allowed. */
    private static final List<AthleteDiscipline> DECLARED = List.of(
            new AthleteDiscipline(SportType.RUNNING, new BigDecimal("40"), null),
            new AthleteDiscipline(SportType.STRENGTH, null, 3));

    private final PlanProposalService service = new PlanProposalService(
            null, null, null, null, null, null, null, null, null, null, null, new ObjectMapper());

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private PlanProposal parse(String reply) {
        return service.parse(ATHLETE, reply, DECLARED, TODAY);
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
     * The window is seven days, and a date outside it is a session nobody will ever resolve.
     *
     * <p>One week is the whole design: a longer block is wrong from the first session that is missed
     * and nothing recomputes it. A reply that quietly plans into October is that failure arriving
     * anyway.
     */
    @Test
    @DisplayName("a day outside the coming week is dropped")
    void datesOutsideTheWindowAreDropped() {
        PlanProposal proposal = parse("""
                {"rationale":"x","sessions":[
                  {"day":"2026-08-12","sport":"RUNNING","km":6},
                  {"day":"2026-10-01","sport":"RUNNING","km":6},
                  {"day":"2026-08-13","sport":"RUNNING","km":6},
                  {"day":"2026-08-20","sport":"RUNNING","km":6},
                  {"day":"2026-08-21","sport":"RUNNING","km":6}
                ]}""");

        // Both edges on purpose. Today is in - a session later today is a real thing to propose -
        // and the 20th is the last day of the window; the 12th, the 21st and October are out.
        assertThat(proposal.getSessions()).hasSize(2);
        assertThat(proposal.getSessions()).allSatisfy(session ->
                assertThat(session.getPlannedOn()).isBetween(TODAY, TODAY.plusDays(7)));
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
        assertThat(read(SERVICE)).contains("proposals.deleteByUserId(userId);\n        proposals.flush();");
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
        assertThat(service).contains("budget.recordCall(userId, \"training-plan\")");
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
        assertThat(service).contains("WHAT THEY HAVE TOLD YOU (their notes and yours). READ THESE FIRST");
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

    /** Wrapped so the assertion above reads as one line; the checked exception is not the point. */
    private static String readSource() {
        try {
            return read(SERVICE);
        } catch (IOException unreadable) {
            throw new AssertionError(unreadable);
        }
    }
}
