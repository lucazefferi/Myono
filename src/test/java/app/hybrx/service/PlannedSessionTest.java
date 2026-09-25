package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * A session the athlete intends to do, on a day.
 *
 * <p>The third kind of training this application holds, and the one that was missing. An activity is
 * a session that happened and was measured; a training plan is a gym routine with no date at all.
 * Until this existed, every part of the application that wanted to talk about the future inferred it
 * from a weekly subtraction — which is why the coach carried an explicit ban on naming a day, and why
 * that ban can now become a boundary instead.
 *
 * <p>What is pinned here is the handful of decisions that would be silently wrong rather than
 * visibly broken: a plan for Thursday that reads as Wednesday in another zone, an hour nobody chose
 * appearing in the coach's mouth, a session ticked off by a workout in the wrong discipline, and
 * advice that carries on discussing a session already done.
 */
class PlannedSessionTest {

    private static final Path ENTITY = Path.of("src/main/java/app/hybrx/model/PlannedSession.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/PlannedSessionService.java");
    private static final Path COMMENTS =
            Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V37__planned_sessions.sql");
    private static final Path REPOSITORY =
            Path.of("src/main/java/app/hybrx/repository/PlannedSessionRepository.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    // ---------- a local day, not an instant ----------

    /**
     * A plan for Thursday is Thursday wherever the athlete is.
     *
     * <p>The one modelling decision in this feature, and the opposite of the one an activity needs.
     * An activity's fact is the instant it happened at, and its calendar day is derived. A plan's
     * fact is the day: stored as a timestamp it would be an instant, which lands on Wednesday or
     * Friday depending on the zone it is read in — and this application has already had that bug
     * twice, in the volume chart and in the clock.
     */
    @Test
    @DisplayName("the day is stored as a date and the time as a time, both in the athlete's calendar")
    void aPlanIsADayNotAnInstant() throws IOException {
        assertThat(read(MIGRATION))
                .contains("planned_on   DATE NOT NULL")
                .contains("planned_at   TIME");
        assertThat(read(ENTITY))
                .as("and the entity agrees: a LocalDate and a LocalTime, never an Instant")
                .contains("private LocalDate plannedOn;")
                .contains("private LocalTime plannedAt;");
    }

    /**
     * A session with no time set shows none, anywhere.
     *
     * <p>"Thursday, long run" is how people plan, so the time is optional — and the consequence
     * reaches all the way into the coach's mouth. A default hour would be a time nobody chose, shown
     * on the card and then quoted back at the athlete as though they had said it.
     */
    @Test
    @DisplayName("no time set means no time shown and none invented")
    void aTimelessSessionStaysTimeless() throws IOException {
        PlannedSessionView timeless = view(LocalDate.of(2026, 8, 13), null);

        assertThat(timeless.hasTime()).isFalse();
        assertThat(timeless.timeLabel()).isEmpty();
        assertThat(read(COMMENTS))
                .as("and the prompt is told so in the line for that session, not in general")
                .contains("no time set - do NOT invent one");
    }

    /** With one set, it is shown as the athlete wrote it. */
    @Test
    @DisplayName("a time that was set is shown")
    void atimeSetIsShown() {
        assertThat(view(LocalDate.of(2026, 8, 13), LocalTime.of(18, 30)).timeLabel())
                .isEqualTo("18:30");
    }

    /**
     * The figure reads the way somebody wrote it.
     *
     * <p>The column is a one-decimal numeric, so 8 comes back as 8.0. The tenth matters when they
     * planned 8.5 and is noise when they planned 8.
     */
    @Test
    @DisplayName("8 km is 8 km, and 8.5 km keeps its half")
    void theDistanceReadsAsWritten() {
        assertThat(described("8.0").distanceLabel(Locale.ENGLISH)).isEqualTo("8");
        assertThat(described("8.5").distanceLabel(Locale.ENGLISH)).isEqualTo("8.5");
        assertThat(view(LocalDate.of(2026, 8, 13), null).distanceLabel(Locale.ENGLISH)).isEmpty();
    }

    /**
     * Overdue is shown, not hidden.
     *
     * <p>A session nobody did and nobody skipped is the most useful line on the page. Quietly
     * dropping it would turn the agenda into a record of successes.
     */
    @Test
    @DisplayName("a session still open after its day has passed is overdue")
    void anUnresolvedSessionIsOverdue() {
        LocalDate today = LocalDate.of(2026, 8, 13);

        assertThat(view(today.minusDays(1), null).isOverdue(today)).isTrue();
        assertThat(view(today, null).isOverdue(today))
                .as("today is not over yet")
                .isFalse();
        assertThat(view(today.plusDays(1), null).isOverdue(today)).isFalse();

        PlannedSession done = new PlannedSession(ATHLETE);
        done.describe(SportType.RUNNING, today.minusDays(1), null, null, null, null, null);
        done.fulfilledBy(java.util.UUID.randomUUID());
        assertThat(PlannedSessionView.of(done, null).isOverdue(today))
                .as("a session that was done is not outstanding")
                .isFalse();
    }

    /** Today and tomorrow read better than a date; anything further out gets the date. */
    @Test
    @DisplayName("today and tomorrow are named, the rest are dated")
    void nearDaysAreNamed() {
        LocalDate today = LocalDate.of(2026, 8, 13);

        assertThat(view(today, null).nearnessKey(today)).isEqualTo("planned.today");
        assertThat(view(today.plusDays(1), null).nearnessKey(today)).isEqualTo("planned.tomorrow");
        assertThat(view(today.plusDays(2), null).nearnessKey(today)).isNull();
    }

    // ---------- fulfilment ----------

    /**
     * A workout that lands closes the session, and nobody ticks a box.
     *
     * <p>An athlete who has to mark their own plan complete stops doing it inside a week, and then
     * the agenda is a list of things that never happened. Matched on the day and the discipline, not
     * on the clock: somebody who planned 07:00 and ran at 09:30 did the session, and demanding the
     * hour agree would leave every plan permanently open.
     */
    @Test
    @DisplayName("an arriving workout fulfils a planned session on the same day and discipline")
    void aWorkoutClosesThePlan() throws IOException {
        String service = read(SERVICE);

        assertThat(service)
                .as("every route in publishes this already - an upload, a sync, a webhook, the app")
                .contains("public void onWorkoutRecorded(ActivityImportedEvent event)");
        assertThat(service)
                .as("the athlete's own calendar day, never the server's")
                .contains("activity.getStartTime().atZone(zone).toLocalDate()");
        assertThat(read(REPOSITORY))
                .as("only sessions still open: a skip is not undone by a workout sharing its day")
                .contains("findByUserIdAndPlannedOnAndSportAndStatus");
    }

    /**
     * One workout to one session.
     *
     * <p>Two runs on a day with one planned close it once. The second run is training on top of the
     * plan, which is a different fact — folding it in would double-count it and tell the coach the
     * athlete completed two sessions they never wrote down.
     */
    @Test
    @DisplayName("fulfilling is idempotent, so a workout announced twice closes one session once")
    void fulfillingTwiceChangesNothing() {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.RUNNING, LocalDate.of(2026, 8, 13), null, null, null, null, null);
        java.util.UUID workout = java.util.UUID.randomUUID();

        session.fulfilledBy(workout);
        java.time.Instant firstTime = session.getUpdatedAt();
        session.fulfilledBy(workout);

        assertThat(session.getStatus()).isEqualTo(PlannedStatus.DONE);
        assertThat(session.getDoneActivityId()).isEqualTo(workout);
        assertThat(session.getUpdatedAt())
                .as("the timestamp is part of what tells the advice it is stale; the same news twice"
                        + " is not news")
                .isEqualTo(firstTime);
    }

    /**
     * A skipped session is kept.
     *
     * <p>Deleting it would leave a week that looks unplanned. "Planned three strength sessions,
     * skipped three" is a conversation a coach can only have if somebody says so.
     */
    @Test
    @DisplayName("skipping keeps the row, and drops any workout linked to it")
    void skippingKeepsTheRow() {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.STRENGTH, LocalDate.of(2026, 8, 13), null, null, null, null, null);
        session.fulfilledBy(java.util.UUID.randomUUID());

        session.skip();

        assertThat(session.getStatus()).isEqualTo(PlannedStatus.SKIPPED);
        assertThat(session.getDoneActivityId()).isNull();

        session.reopen();
        assertThat(session.getStatus()).isEqualTo(PlannedStatus.PLANNED);
    }

    // ---------- what the coach is told ----------

    /**
     * The ban on naming a day becomes a boundary.
     *
     * <p>It was an absolute prohibition, and correctly so: everything the coach knew about the future
     * was a weekly subtraction, so "your session on Thursday" was an invention. A row here is
     * somebody actually saying Thursday, so the permission is granted for exactly those lines — and
     * refused, in the same prompt, for the weekly totals it sits beside.
     */
    @Test
    @DisplayName("a day may be named for a dated session and for nothing else")
    void namingADayIsAllowedOnlyWhereSomebodyDatedIt() throws IOException {
        String comments = read(COMMENTS);

        assertThat(comments)
                .contains("SESSIONS THE ATHLETE HAS WRITTEN DOWN")
                .contains("These are dated")
                .contains("so you MAY name the day");
        assertThat(comments)
                .as("with nothing dated, the old prohibition stands unchanged")
                .contains("So do not name a day or an hour for any session.");
        assertThat(comments)
                .as("and the weekly totals beside them never get a day, dated sessions or not")
                .contains("Do not attach a day or a time");
    }

    /**
     * A written-down session is still subject to the athlete's notes.
     *
     * <p>The exact failure this application has already had once: a block of concrete outstanding
     * targets beat a prose note about a dislocated collarbone, because the block was specific and the
     * note was not. A dated session is more concrete still, so it needs the same precedence stated.
     */
    @Test
    @DisplayName("a planned session does not override an injury in the notes")
    void theNotesStillWin() throws IOException {
        assertThat(read(COMMENTS))
                .contains("Still subject to their notes")
                .contains("say the session is set aside");
    }

    /**
     * Sessions planned and never recorded are their own fact.
     *
     * <p>Not folded in with the ones still ahead: "planned three, recorded none" is a different
     * conversation from "planned nothing", and unrecorded is not the same as not done.
     */
    @Test
    @DisplayName("missed sessions are stated separately, and carefully")
    void missedSessionsAreTheirOwnFact() throws IOException {
        String comments = read(COMMENTS);

        assertThat(comments).contains("SESSIONS THEY PLANNED AND DID NOT RECORD");
        assertThat(comments)
                .as("they may simply not have logged it, which is not a failure to train")
                .contains("Unrecorded is not the same as not done");
    }

    /**
     * Every card's advice notices when the plan changes.
     *
     * <p>The standing rule for this application: a change in training is taken into account
     * everywhere, not on the card that happens to mention it. Unlike the gym schedules — which are in
     * one box's fingerprint only, because only one box is told about them — the dated sessions are
     * shared context for all of them, so they belong in the shared half.
     *
     * <p>Read once for the whole page and threaded through, not once per box. It was inside the loop,
     * which meant four identical queries per dashboard render — and four chances for the page to
     * straddle a change and give two boxes different opinions about the same week.
     */
    @Test
    @DisplayName("planning, moving or completing a session marks every card's advice stale")
    void thePlanIsInEveryFingerprint() throws IOException {
        String comments = read(COMMENTS);

        assertThat(comments)
                .as("read once for the page, before the loop over the boxes")
                .contains("String plannedFacts = shortDigest(planned.fingerprint(userId));")
                .as("and folded into the shared half, before the per-box branch, so no box "
                        + "can be left out of it")
                .contains("+ \"-\" + summaryFacts + \"-\" + plannedFacts")
                .as("behind the fingerprint of the prompt that wrote it, so rewording the coach"
                        + " retires every sentence the previous one produced")
                .contains("return PROMPT_FINGERPRINT + \"-\" + summaryFacts")
                .as("beside the two that were added with it: a note the athlete wrote and the third"
                        + " of the day, which make a morning's sentence stale just as surely as a"
                        + " session landing does")
                .contains("shortDigest(notesFingerprint(userId))")
                .contains("AthleteMoment.stretchOfDay(");
        assertThat(read(SERVICE))
                .as("and the digest covers every field the prompt states, including the status -"
                        + " which is what stops the advice discussing a session already done")
                .contains(".append(':').append(session.getStatus())");
    }

    // ---------- the form ----------

    /**
     * The bounds are in both places, and they agree.
     *
     * <p>The service is where the athlete gets a sentence they can read; the CHECK constraints are
     * what holds if anything ever writes to the table without going through it. Two copies of a rule
     * is a cost worth paying here, and it is only safe while they say the same thing — which is what
     * this asserts.
     */
    @Test
    @DisplayName("the kilometre and minute bounds match between the service and the table")
    void theBoundsAgree() throws IOException {
        assertThat(read(MIGRATION))
                .contains("distance_km IS NULL OR distance_km BETWEEN 0.1 AND 500")
                .contains("duration_min IS NULL OR duration_min BETWEEN 5 AND 600");
        assertThat(read(SERVICE))
                .contains("SHORTEST_KM = new BigDecimal(\"0.1\")")
                .contains("LONGEST_KM = new BigDecimal(\"500\")")
                .contains("SHORTEST_MINUTES = 5")
                .contains("LONGEST_MINUTES = 600");
    }

    /**
     * A schedule from somebody else's account is refused, not stored.
     *
     * <p>The plan id arrives from a form, so it is a value a browser sent us. Stored unchecked it
     * would be rendered back as a routine name the athlete never wrote — a small leak, and the kind
     * that is invisible until it is somebody's.
     */
    @Test
    @DisplayName("a gym schedule is checked against the athlete's own before it is stored")
    void aForeignScheduleIsRefused() throws IOException {
        assertThat(read(SERVICE))
                .contains("if (plans.find(userId, planId).isEmpty())")
                .contains("planned.error.plan");
    }

    /**
     * A decimal comma is a number.
     *
     * <p>An Italian keyboard offers a comma, and the athlete typing 8,5 has typed eight and a half
     * kilometres. Rejecting it would be rejecting their own numbers back at them.
     */
    @Test
    @DisplayName("8,5 is accepted as 8.5")
    void aDecimalCommaIsANumber() throws IOException {
        // La virgola la legge Decimals, la porta unica dei decimali scritti (S-022): qui si guarda
        // che la distanza passi di li', e li' che 8,5 sia otto e mezzo.
        assertThat(read(SERVICE)).contains("Decimals.parse(form.distanceKm())");
        assertThat(app.hybrx.dto.Decimals.parse("8,5")).isEqualByComparingTo("8.5");
    }

    /** Nothing in this feature costs a completion; writing down Thursday is not a question. */
    @Test
    @DisplayName("planning a session never calls the model")
    void planningIsFree() throws IOException {
        String service = read(SERVICE);

        assertThat(service)
                .as("no coach, no budget guard, nothing billed")
                .doesNotContain("OneShotCoach")
                .doesNotContain("CoachClient")
                .doesNotContain("AiBudgetGuard");
    }

    // ---------- fixtures ----------

    private static final java.util.UUID ATHLETE = java.util.UUID.randomUUID();

    private static PlannedSessionView view(LocalDate day, LocalTime time) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.RUNNING, day, time, null, null, null, null);
        return PlannedSessionView.of(session, null);
    }

    private static PlannedSessionView described(String km) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.RUNNING, LocalDate.of(2026, 8, 13), null,
                new java.math.BigDecimal(km), null, null, null);
        return PlannedSessionView.of(session, null);
    }

    /** The weekday comes from Java's locale data, not from a translation this project maintains. */
    @Test
    @DisplayName("the weekday is named in the athlete's own language")
    void theWeekdayFollowsTheLocale() {
        PlannedSessionView thursday = view(LocalDate.of(2026, 8, 13), null);

        assertThat(thursday.dayName(Locale.ITALIAN)).isEqualTo("giovedì");
        assertThat(thursday.dayName(Locale.ENGLISH)).isEqualTo("Thursday");
    }

    /**
     * Today's row has an edge, and the row knows which day it is on.
     *
     * <p>The agenda is seven rows of dates that all look alike, and the eye finds a coloured edge before
     * it reads any of them. Its own method rather than comparing {@code nearnessKey} to the string
     * "planned.today": a stripe that appears because a message key matched breaks the day somebody
     * renames the key, silently and in the one place the athlete looks first.
     */
    @Test
    @DisplayName("a session knows whether it is today, without reading a message key")
    void todayIsMarked() throws IOException {
        LocalDate today = LocalDate.of(2026, 8, 13);

        assertThat(view(today, null).isToday(today)).isTrue();
        assertThat(view(today.plusDays(1), null).isToday(today)).isFalse();
        assertThat(view(today, null).isToday(null)).as("no today given, nothing is today").isFalse();

        assertThat(Files.readString(
                        Path.of("src/main/resources/templates/training/planned.html"),
                        StandardCharsets.UTF_8))
                .contains("${entry.isToday(today)} ? ' planned-is-today' : ''");
        assertThat(Files.readString(
                        Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8))
                .as("a border, so it takes part in layout and can never land on the text")
                .contains(".planned-item.planned-is-today {\n  border-left: 3px solid var(--accent);");
    }
}
