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
     * The divider between the two weeks, in one loop with the rows.
     *
     * <p>It was written as a second {@code th:each} over the same list, which does not interleave —
     * it emits every divider and then every day. Reported with "SETTIMANA PROSSIMA" printed above
     * Monday the 10th, a day already gone: the label was in the right list and at the wrong end of
     * it.
     */
    @Test
    @DisplayName("the week divider is emitted inside the day loop, not before it")
    void theDividerIsInterleaved() throws IOException {
        String page = read(PAGE);

        assertThat(page)
                .as("one iteration, on a block that emits no tag of its own")
                .contains("<th:block th:each=\"slot, it : ${agendaWeek}\">");
        assertThat(page)
                .as("and the divider is a condition inside it, not a loop of its own")
                .contains("<li class=\"agenda-week-break\" th:if=\"${slot.startsWeek() and !it.first}\"")
                .doesNotContain("<li class=\"agenda-week-break\" th:each=");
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
