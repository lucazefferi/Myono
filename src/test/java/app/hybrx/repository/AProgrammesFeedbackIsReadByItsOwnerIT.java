package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;

/**
 * Il feedback di un blocco di preparazione si legge solo con l'atleta che lo possiede.
 *
 * <p>La tabella non ha un {@code user_id}: il proprietario è quello del ciclo. Finché nessuno la
 * rileggeva non contava; dal 25/09 la legge il coach (contesto del coach, passo 3), e la proprietà
 * sta dentro la query come in ogni altra lettura, non nel servizio che la chiama.
 */
@SpringBootTest
@RequiresDocker
class AProgrammesFeedbackIsReadByItsOwnerIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ProgrammeFeedbackRepository feedback;

    private UUID owner;
    private UUID stranger;
    private UUID cycle;

    @BeforeEach
    void aCycleWithTwoWeeksOfFeedback() {
        jdbc.update("DELETE FROM users");
        owner = app.hybrx.ItUsers.insert(jdbc, "owner");
        stranger = app.hybrx.ItUsers.insert(jdbc, "stranger");
        cycle = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO macro_cycles (id, user_id, goal, race_on, started_on)
                VALUES (?, ?, 'HYROX', current_date + 60, current_date - 14)
                """, cycle, owner);
        weekSaid(2, "LESS_VOLUME", "troppo, gambe vuote");
        weekSaid(1, "MORE_VOLUME", "facile");
    }

    @Test
    @DisplayName("l'atleta legge il suo feedback, dalla settimana più recente; un altro con lo stesso ciclo niente")
    void onlyTheOwnerReadsIt() {
        assertThat(feedback.findForTheCoach(owner, cycle))
                .extracting(row -> (int) row.getWeekNumber())
                .containsExactly(2, 1);
        assertThat(feedback.findForTheCoach(stranger, cycle)).isEmpty();
    }

    private void weekSaid(int week, String adjustment, String note) {
        jdbc.update("""
                INSERT INTO macro_cycle_feedback (id, cycle_id, week_number, adjustment, note)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), cycle, week, adjustment, note);
    }
}
