package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * Le pillole di «Questa settimana» (Luca, 04/11, mock A): sette, una per giorno da lunedì - nell'accento i giorni con un
 * allenamento fatto, oggi nel dettaglio, il resto grigio. Fino al 04/11 erano una colonnina per seduta, e una settimana con
 * quattro sedute ne aveva quattro.
 */
class WeekColumnsTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static PlannedSessionView session(int day, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, MONDAY.plusDays(day), null, null, null, null, null,
                null, status, null, null, null, null);
    }

    @Test
    @DisplayName("sette giorni: lunedì fatto, mercoledì oggi, il resto grigio; la settimana prima e dopo non contano")
    void sevenDays() {
        LocalDate wednesday = MONDAY.plusDays(2);
        List<PlannedSessionView> sessions = List.of(session(4, PlannedStatus.PLANNED), session(0, PlannedStatus.DONE),
                session(2, PlannedStatus.PLANNED), session(1, PlannedStatus.SKIPPED), session(-1, PlannedStatus.DONE),
                session(7, PlannedStatus.DONE));

        assertThat(WeekColumns.of(sessions, Set.of(), MONDAY, wednesday).states())
                .containsExactly("done", "todo", "today", "todo", "todo", "todo", "todo");
        assertThat(WeekColumns.of(List.of(), Set.of(), MONDAY, wednesday).states()).as("anche senza sedute, sette")
                .hasSize(7).containsOnly("todo", "today");
    }

    @Test
    @DisplayName("un allenamento registrato senza una seduta accende il suo giorno, e oggi fatto è fatto")
    void aWorkoutLightsItsDay() {
        LocalDate wednesday = MONDAY.plusDays(2);
        assertThat(WeekColumns.of(List.of(), Set.of(MONDAY.plusDays(1), wednesday, MONDAY.minusDays(1)), MONDAY, wednesday)
                .states()).containsExactly("todo", "done", "done", "todo", "todo", "todo", "todo");
    }
}
