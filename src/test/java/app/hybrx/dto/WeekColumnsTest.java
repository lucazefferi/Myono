package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * Le colonnine di «Questa settimana» (Luca, 02/11): una per seduta della settimana, nell'ordine dei giorni - fatta, di oggi, o
 * il resto (da fare o mancata). L'esempio del mock: due fatte, una oggi, una mancata.
 */
class WeekColumnsTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static PlannedSessionView session(int day, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, MONDAY.plusDays(day), null, null, null, null, null,
                null, status, null, null, null, null);
    }

    @Test
    @DisplayName("due fatte, una oggi, una mancata, nell'ordine dei giorni; la settimana prima e dopo non contano")
    void theMockExample() {
        LocalDate wednesday = MONDAY.plusDays(2);
        List<PlannedSessionView> sessions = List.of(session(4, PlannedStatus.PLANNED), session(0, PlannedStatus.DONE),
                session(2, PlannedStatus.PLANNED), session(1, PlannedStatus.DONE), session(-1, PlannedStatus.DONE),
                session(7, PlannedStatus.PLANNED));

        assertThat(WeekColumns.of(sessions, MONDAY, wednesday).states()).containsExactly("done", "done", "today", "todo");
        assertThat(WeekColumns.of(List.of(session(2, PlannedStatus.DONE)), MONDAY, wednesday).states())
                .as("quella di oggi già fatta è fatta").containsExactly("done");
        assertThat(WeekColumns.of(List.of(), MONDAY, wednesday).any()).isFalse();
    }
}
