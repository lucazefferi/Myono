package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The agenda page, and the three faults reported against it in one sitting.
 *
 * <p>All three came from the same thing: a week grid was added beside a list that already existed,
 * and nobody decided what each of the two was for. <i>"Questa schermata è un casino, ripete le stesse
 * cose e non si capisce a cosa dovrebbe servire."</i>
 */
class AgendaPageTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path ACTIONS =
            Path.of("src/main/resources/templates/fragments/planned-actions.html");
    private static final Path SERVICE =
            Path.of("src/main/java/app/koraei/service/PlannedSessionService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Seven rows, and a month calendar for everything past them.
     *
     * <p>The grid used to grow a second week of rows at the weekend, with a "SETTIMANA PROSSIMA"
     * divider between them. Two faults lived there: the divider was written as a second
     * {@code th:each} over the same list, which does not interleave but emits every divider and then
     * every day — it printed the label above a Monday already gone — and the rows themselves were
     * seven days chosen by the day somebody happened to look, so anybody opening the page midweek
     * could see nothing beyond Sunday.
     *
     * <p>Both go away with the same change: the week is always its own seven rows, and what lies
     * beyond them is a calendar of the whole month. Asked for in those words — "la settimana
     * prossima deve mostrare calendario del mese completo".
     */
    @Test
    @DisplayName("the week is seven rows, and the month beyond it is a calendar")
    void theWeekIsAWeekAndTheMonthIsACalendar() throws IOException {
        String page = read(PAGE);

        assertThat(page)
                .as("one iteration, on a block that emits no tag of its own")
                .contains("<th:block th:each=\"slot : ${agendaWeek}\">");
        assertThat(page)
                .as("no divider and no second week of rows to divide")
                .doesNotContain("agenda-week-break");
        assertThat(read(SERVICE))
                .as("the grid is this week, whatever day it is read on")
                .contains("LocalDate last = week.sunday();");

        assertThat(page)
                .as("and the month is drawn as a calendar under it")
                .contains("${agendaMonth.cells()}")
                .contains("agenda-month-grid");
        assertThat(read(SERVICE))
                .as("whole weeks, so the columns are weekdays all the way down")
                .contains("previousOrSame(java.time.DayOfWeek.MONDAY)");
    }

    /**
     * A day on the calendar opens the form on that day, with a link rather than a script.
     *
     * <p>The Content-Security-Policy has no {@code unsafe-inline}, and a calendar that only comes
     * alive once a file has arrived is a calendar that does nothing on a slow connection. Days
     * already gone are not links at all: nobody plans backwards, and a control that refuses every
     * press is worse than no control.
     */
    @Test
    @DisplayName("tapping a day opens the form on it, and the past is not tappable")
    void aDayOpensTheForm() throws IOException {
        String page = read(PAGE);

        assertThat(page).contains("@{/planned(day=${cell.isoDay()})}");
        assertThat(page)
                .as("only from today onwards")
                .contains("th:if=\"${cell.isPlannable()}\"")
                .contains("th:unless=\"${cell.isPlannable()}\"");
        assertThat(page)
                .as("and the form opens on the day that was tapped")
                .contains("th:value=\"${chosenDay}\"");
        // Il modulo sta subito sotto il calendario, e il titolo li apre tutti e due: erano separati
        // da una carta intera, quindi toccare un giorno portava a un modulo che non si vedeva.
        assertThat(page.indexOf("#{planned.manual.heading}"))
                .as("the heading opens the calendar")
                .isLessThan(page.indexOf("class=\"agenda-month\""));
        assertThat(page.indexOf("class=\"agenda-month\""))
                .as("and the form follows it, inside the same card")
                .isLessThan(page.indexOf("class=\"planned-form\""));
        assertThat(page.indexOf("class=\"planned-form\""))
                .isLessThan(page.indexOf("class=\"planned-propose\""));
        assertThat(read(Path.of(
                "src/main/java/app/koraei/controller/PlannedSessionController.java")))
                .as("read back as a date, so nothing else can reach the field")
                .contains("java.time.LocalDate.parse(day.strip()).toString()");
    }

    /**
     * Only three disciplines can be written down, and one that is already stored survives an edit.
     *
     * <p>"Permettere di inserire solo allenamento di corsa camminata e palestra" — the three the
     * application can follow all the way through, with a schedule to load, a distance to compare and
     * an imported activity to close the day with. The dropdown offering three is not the control:
     * the server accepts three too, or changing the posted value would plan a swim.
     *
     * <p>The exception is a session that already carries something else — planned before the list
     * narrowed, or accepted from a coach's week, which is held to the athlete's declared disciplines
     * instead. Moving one of those to another day must not silently turn it into a run.
     */
    @Test
    @DisplayName("three disciplines to choose from, and an older one is not rewritten")
    void onlyThreeCanBePlanned() throws IOException {
        assertThat(read(Path.of("src/main/java/app/koraei/model/SportType.java")))
                .contains("return List.of(RUNNING, WALKING, STRENGTH);");
        assertThat(read(Path.of(
                "src/main/java/app/koraei/controller/PlannedSessionController.java")))
                .as("the form offers those three")
                .contains("SportType.plannable()");
        assertThat(read(SERVICE))
                .as("and the server accepts those three, plus whatever the session already was")
                .contains("if (!SportType.plannable().contains(sport) && sport != alreadyStored) {")
                .contains("parse(userId, form, found.get().getSport())");
        assertThat(read(ACTIONS))
                .as("the edit control keeps a discipline it could not otherwise show")
                .contains("th:if=\"${!sports.contains(entry.sport())}\"");
    }

    /**
     * A day already trained does not say "rest".
     *
     * <p>The grid reads planned sessions, so a workout done without having been planned first was in
     * neither the table nor the row — and the row said "riposo" on a day its owner had run. That is
     * worse than an empty row: it is the application being confidently wrong about the athlete's own
     * week, on the page whose whole job is to show that week.
     */
    @Test
    @DisplayName("the days already gone show what was actually trained")
    void pastDaysShowWhatHappened() throws IOException {
        assertThat(read(SERVICE))
                .as("what was done is read for the days behind today")
                .contains("activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(")
                .as("and a workout that closed a planned session is not drawn twice")
                .contains("alreadyShown.contains(activity.getId())");
        assertThat(read(SERVICE))
                .as("a day with a workout on it is not free, or the CSS prints 'rest' over it")
                .contains("return sessions.isEmpty() && done.isEmpty();");
        assertThat(read(PAGE))
                .as("only behind today: ahead of it there is nothing to have happened")
                .contains("th:if=\"${slot.isPast(today)}\"");
    }

    /**
     * One session, one place on the page.
     *
     * <p>The grid and the list were the same sessions, one under the other, and only the list could
     * be acted on. They are split by which days they cover — the grid owns the week, the list holds
     * what falls outside it — and the actions moved into a fragment so that splitting them costs the
     * athlete nothing.
     */
    @Test
    @DisplayName("the list holds only what the grid cannot show, and both can act on a session")
    void nothingIsDrawnTwice() throws IOException {
        assertThat(read(SERVICE))
                .as("the list is the remainder: beyond the grid, or unresolved before this Monday")
                .contains("public List<PlannedSessionView> outsideTheWeek(UUID userId)")
                .contains("session.plannedOn().isAfter(lastOnGrid)")
                .contains("session.plannedOn().isBefore(week.monday())");
        assertThat(read(Path.of(
                "src/main/java/app/koraei/controller/PlannedSessionController.java")))
                .as("and the page is given that, not the whole agenda")
                .contains("planned.outsideTheWeek(user.id())");

        String page = read(PAGE);
        assertThat(page)
                .as("both places render the same controls from one definition")
                .contains("~{fragments/planned-actions :: actions(${booked}, ${sports}, ${plans})}")
                .contains("~{fragments/planned-actions :: actions(${entry}, ${sports}, ${plans})}");
        assertThat(read(ACTIONS))
                .as("skip, put back, delete and correct - all four, in the fragment")
                .contains("'/skip'").contains("'/reopen'").contains("'/delete'")
                .contains("class=\"planned-edit\"");
        assertThat(read(ACTIONS))
                .as("and deleting still asks first")
                .contains("data-confirm=#{planned.deleteConfirm}");
    }
}
