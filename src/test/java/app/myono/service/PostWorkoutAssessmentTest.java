package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;

/**
 * The day read against the day's plan.
 *
 * <p>The card about the last session could say what the athlete did. It could not say whether it was
 * what they meant to do, which is most of what somebody wants read back after a session: "nine
 * kilometres" is a fact they already know, and "nine where you had written eight, third day running,
 * and your easy day is tomorrow" is coaching. Possible only now that a session can be written down
 * with a day on it.
 *
 * <p>Two halves, both pinned here. What the athlete sees — the recorded figures beside the planned
 * ones on the agenda — and what the coach is told, which is the same comparison plus the rules for
 * saying it without turning the card into a scolding.
 */
class PostWorkoutAssessmentTest {

    private static final Path COMMENTS =
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/myono/service/PlannedSessionService.java");

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 13);

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    // ---------- the comparison ----------

    /**
     * Distance against distance, minutes against minutes.
     *
     * <p>Comparing a planned distance with a recorded duration is the same category error the volume
     * chart exists to avoid: they are not the same quantity, and a percentage made of the two would
     * be a number with no meaning that nonetheless looks authoritative.
     */
    @Test
    @DisplayName("the percentage compares like with like")
    void thePercentageComparesTheSameQuantity() {
        assertThat(planned(new BigDecimal("8.0"), null).recorded(new BigDecimal("7.2"), 52)
                .percentOfPlan())
                .as("7.2 of a planned 8 km")
                .isEqualTo(90);
        assertThat(planned(null, (short) 60).recorded(null, 45).percentOfPlan())
                .as("45 of a planned 60 minutes")
                .isEqualTo(75);
        assertThat(planned(new BigDecimal("8.0"), null).recorded(null, 52).percentOfPlan())
                .as("a planned distance and a recorded duration are not comparable")
                .isNull();
    }

    /**
     * A plan with no figure in it gets no percentage.
     *
     * <p>"Thursday, legs" is a real plan and a useful one. "You did 100% of it" is not a fact about
     * anything, and printing it would make the whole column untrustworthy.
     */
    @Test
    @DisplayName("a plan with no number to compare against gets no comparison")
    void aPlanWithoutFiguresGetsNoPercentage() {
        assertThat(planned(null, null).recorded(new BigDecimal("7.2"), 52).percentOfPlan()).isNull();
    }

    /** And a session with nothing recorded against it shows nothing rather than a zero. */
    @Test
    @DisplayName("a session with no recorded figures says so by staying quiet")
    void nothingRecordedShowsNothing() {
        PlannedSessionView open = planned(new BigDecimal("8.0"), null).recorded(null, null);

        assertThat(open.hasActual()).isFalse();
        assertThat(open.actualDistanceLabel(java.util.Locale.ENGLISH)).isEmpty();
        assertThat(open.percentOfPlan())
                .as("a zero here would read as \"went out and covered nothing\"")
                .isNull();
    }

    /** The recorded figure reads like the planned one: 7.2, not 7.20; 8, not 8.0. */
    @Test
    @DisplayName("the recorded distance is printed the way a person writes it")
    void theRecordedDistanceReadsCleanly() {
        assertThat(planned(null, null).recorded(new BigDecimal("8.0"), null).actualDistanceLabel(java.util.Locale.ENGLISH))
                .isEqualTo("8");
        assertThat(planned(null, null).recorded(new BigDecimal("7.2"), null).actualDistanceLabel(java.util.Locale.ENGLISH))
                .isEqualTo("7.2");
    }

    // ---------- what the athlete sees ----------

    /**
     * The agenda puts the two figures on one line, which is the only way either means anything.
     *
     * <p>Rendered, since the 26/09: the figures moved from the list to the session's panel (taglio
     * 3), and a source scan for three expressions would stay green on a panel that never shows them.
     */
    @Test
    @DisplayName("the agenda shows what was recorded beside what was planned")
    void theAgendaShowsBoth() {
        app.myono.dto.PlannedSessionView run = new app.myono.dto.PlannedSessionView(
                java.util.UUID.randomUUID(), app.myono.model.SportType.RUNNING,
                app.myono.view.AgendaPages.OGGI, null, new BigDecimal("8.0"), (short) 45, null, null,
                null, app.myono.model.PlannedStatus.DONE, new BigDecimal("7.2"), 52);
        app.myono.dto.PlannedSessionView gym = new app.myono.dto.PlannedSessionView(
                java.util.UUID.randomUUID(), app.myono.model.SportType.STRENGTH,
                app.myono.view.AgendaPages.OGGI.plusDays(1), null, null, null, null, null,
                null, app.myono.model.PlannedStatus.DONE, null, 50);
        String page = app.myono.view.AgendaPages.planned(model -> model.put("agendaWeek",
                app.myono.view.AgendaPages.settimana(run, gym)));

        String state = app.myono.view.AgendaPages.element(
                app.myono.view.AgendaPages.element(page, "id=\"seduta-" + run.id() + "\""),
                "agenda-sheet-state");
        assertThat(state).contains("Fatta").contains("7,2 km").contains("52 min").contains("90%");
        assertThat(app.myono.view.AgendaPages.element(
                        app.myono.view.AgendaPages.element(page, "id=\"seduta-" + gym.id() + "\""),
                        "agenda-sheet-state"))
                .as("and the percentage only where there was a figure to compare against")
                .contains("50 min")
                .doesNotContain("%");
    }

    /**
     * One read for the page, not one per row.
     *
     * <p>A week of closed sessions each carry the id of the workout that closed them. Looking those
     * up individually is a query per row on a page whose whole job is to be scanned — the shape of
     * slowness that only shows up once somebody uses the feature properly.
     */
    @Test
    @DisplayName("the recorded workouts are fetched in one tenant-scoped read")
    void theWorkoutsAreFetchedInOneRead() throws IOException {
        assertThat(read(SERVICE))
                .contains("activities.findByUserIdAndIdIn(userId, recorded)");
        assertThat(read(Path.of("src/main/java/app/myono/repository/ActivityRepository.java")))
                .as("with the athlete in the signature: findAllById would answer for anybody")
                .contains("List<Activity> findByUserIdAndIdIn(");
    }

    // ---------- what the coach is told ----------

    /** The plan of the workout's day reaches the card that assesses it, and only that card. */
    @Test
    @DisplayName("the last-session card is given what was planned for the day of the workout")
    void theCardIsGivenTheDaysPlan() throws IOException {
        String comments = read(COMMENTS);

        assertThat(comments).contains("appendAgainstThePlan(text, userId, day, today);");
        assertThat(comments).contains("WHAT THEY HAD PLANNED FOR ");
        assertThat(comments)
                .as("with the figures, so the reading can be specific rather than approving")
                .contains("% of what was planned");
    }

    /**
     * Every outcome is stated, not only the flattering one.
     *
     * <p>A session done, one skipped and one still open at eight in the evening are three different
     * things to say about the same day. Filtering to the completed ones would let the coach describe
     * as unplanned a day on which the athlete planned three sessions and dropped them.
     */
    @Test
    @DisplayName("done, skipped and still-open are each said as what they are")
    void everyOutcomeIsStated() throws IOException {
        String comments = read(COMMENTS);

        assertThat(comments).contains("-> done, with no figures recorded against it");
        assertThat(comments).contains("-> still open: not recorded yet today");
        assertThat(comments).contains("-> they skipped it deliberately");
        // Revisione del 22/11: «ancora da fare» valeva anche sotto «not recorded» di un giorno passato.
        assertThat(comments).contains(".append(isToday ? AN_OPEN_SESSION_TODAY : AN_OPEN_SESSION_BEFORE)");
        assertThat(DashboardCommentService.AN_OPEN_SESSION_BEFORE).doesNotContain("something still to do")
                .contains("Do not present it as still to do");
        assertThat(read(SERVICE))
                .as("read without a status filter, which is what makes that possible")
                .contains("return view(userId, sessions.between(userId, day, day));");
    }

    /**
     * A day nobody planned is not a day the athlete departed from a plan.
     *
     * <p>The failure this avoids is the coach's favourite: given no plan, it invents the sense that
     * one was missed. Said explicitly, because silence in a prompt is filled in.
     */
    @Test
    @DisplayName("with nothing planned, the coach is told there was no plan to depart from")
    void anUnplannedDayIsNotADeparture() throws IOException {
        assertThat(read(COMMENTS))
                .contains("Nothing was planned for ").contains(", so what they did was their own call")
                .contains("Do not imply they departed from a plan; there was none");
    }

    /**
     * Nothing here scolds, and that is a design decision rather than politeness.
     *
     * <p>A session shorter than planned has a dozen honest causes. An athlete told off for one stops
     * writing plans down, and then this whole section has nothing to read — the feature would destroy
     * its own input inside a fortnight.
     */
    @Test
    @DisplayName("falling short of the plan is read, never punished")
    void theReadingDoesNotScold() throws IOException {
        String comments = read(COMMENTS);

        assertThat(comments).contains("Do not scold");
        assertThat(comments)
                .as("and the reason, so a later edit knows what it would be giving up")
                .contains("writing plans down at all");
        assertThat(comments)
                .as("a session still to do this evening is not a session missed")
                .contains("is not a failure yet");
        assertThat(comments)
                .as("and training nobody planned still counts")
                .contains("towards their week exactly the same");
    }

    /**
     * The comparison lives on one card.
     *
     * <p>The same reading on the eating card and the load card would be one sentence written three
     * times from three separate completions — the mistake the per-card subjects were introduced to
     * stop.
     */
    @Test
    @DisplayName("only the card about the last session makes this comparison")
    void oneCardMakesTheComparison() throws IOException {
        String comments = read(COMMENTS);
        int calls = comments.split("appendAgainstThePlan\\(", -1).length - 1;

        // Dal 02/12 una chiamata, nel contesto della valutazione (appendTheWorkoutAlone): il giorno dell'allenamento in cima,
        // che sia oggi o no. Dal 22/11 al 02/12 erano due, oggi e il giorno della seduta piu' recente.
        assertThat(calls)
                .as("one definition and one call site, on the last-session card")
                .isEqualTo(2);
    }

    // ---------- fixtures ----------

    /** A planned session, before anything is recorded against it. */
    private static Planned planned(BigDecimal km, Short minutes) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.RUNNING, TODAY, null, km, minutes, null, null);
        return new Planned(session);
    }

    /** Two-step so the fixtures read as "planned this, recorded that". */
    private record Planned(PlannedSession session) {

        PlannedSessionView recorded(BigDecimal km, Integer minutes) {
            if (km != null || minutes != null) {
                session.fulfilledBy(UUID.randomUUID());
            }
            return PlannedSessionView.of(session, null, km, minutes);
        }
    }
}
