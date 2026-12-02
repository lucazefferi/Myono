package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.repository.PlannedSessionEaseRepository.Ease;

/**
 * Com'era una seduta prima del primo alleggerimento (V146, 06/10), su PostgreSQL: la riga non ha un {@code user_id} e
 * l'atleta sta nel join con {@code planned_sessions}, quindi è qui che si vede se un'altra seduta si scrive, si legge o
 * si cancella. E i nulli di una seduta a minuti, che dentro un {@code INSERT ... SELECT} un mock non scrive mai.
 */
@SpringBootTest
@RequiresDocker
class ASessionRemembersWhatItWasIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlannedSessionEaseRepository eases;

    @Test
    @DisplayName("i km di prima e di dopo tornano, e un secondo alleggerimento riscrive la stessa riga")
    void kmComeBackAndASecondEaseRewritesTheRow() {
        UUID athlete = ItUsers.insert(jdbc, "alleggerita-km");
        UUID run = session(athlete);

        eases.remember(athlete, run, new BigDecimal("8.0"), null, new BigDecimal("6.4"), null);
        Map<UUID, Ease> first = eases.of(athlete, List.of(run));
        assertThat(first).containsOnlyKeys(run);
        assertThat(first.get(run)).usingRecursiveComparison().ignoringFields("easedAt")
                .isEqualTo(new Ease(new BigDecimal("8.0"), null, new BigDecimal("6.4"), null));
        // L'ora dell'alleggerimento si scrive e si rilegge (01/12): un dolore rivalutato dopo lo decide di nuovo.
        assertThat(first.get(run).easedAt()).isNotNull();

        eases.remember(athlete, run, new BigDecimal("8.0"), null, new BigDecimal("4.0"), null);
        Ease now = eases.of(athlete, List.of(run)).get(run);
        assertThat(now.kmBefore()).isEqualByComparingTo("8");
        assertThat(now.holdsFor(new BigDecimal("4"), null)).as("4 e 4.0 sono la stessa seduta").isTrue();
        assertThat(rows(run)).isEqualTo(1);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("i minuti senza km: i nulli passano, e tornano nulli")
    void minutesWithoutKm() {
        UUID athlete = ItUsers.insert(jdbc, "alleggerita-minuti");
        UUID hyrox = session(athlete);

        eases.remember(athlete, hyrox, null, (short) 60, null, (short) 45);

        Ease read = eases.of(athlete, List.of(hyrox)).get(hyrox);
        assertThat(read).usingRecursiveComparison().ignoringFields("easedAt")
                .isEqualTo(new Ease(null, (short) 60, null, (short) 45));
        assertThat(read.easedAt()).isNotNull();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("la seduta di un altro atleta non si scrive, non si legge e non si cancella")
    void anotherAthletesSessionIsOutOfReach() {
        UUID mine = ItUsers.insert(jdbc, "alleggerita-mia");
        UUID theirs = ItUsers.insert(jdbc, "alleggerita-altrui");
        UUID theirRun = session(theirs);

        eases.remember(mine, theirRun, new BigDecimal("10"), null, new BigDecimal("8"), null);
        assertThat(rows(theirRun)).as("scritta con l'id di un altro").isZero();

        eases.remember(theirs, theirRun, new BigDecimal("10"), null, new BigDecimal("8"), null);
        assertThat(eases.of(mine, List.of(theirRun))).as("letta con l'id di un altro").isEmpty();
        eases.forget(mine, theirRun);
        assertThat(rows(theirRun)).as("cancellata con l'id di un altro").isEqualTo(1);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", mine, theirs);
    }

    @Test
    @DisplayName("«annulla» la toglie, e se ne va con la seduta")
    void forgetAndCascade() {
        UUID athlete = ItUsers.insert(jdbc, "alleggerita-annulla");
        UUID run = session(athlete);
        UUID swim = session(athlete);
        eases.remember(athlete, run, new BigDecimal("8"), null, new BigDecimal("6.4"), null);
        eases.remember(athlete, swim, null, (short) 40, null, (short) 30);

        eases.forget(athlete, run);
        jdbc.update("DELETE FROM planned_sessions WHERE id = ?", swim);

        assertThat(rows(run)).isZero();
        assertThat(rows(swim)).isZero();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("una riga senza niente di prima il database la rifiuta")
    void aRowWithoutBeforeIsRefused() {
        UUID athlete = ItUsers.insert(jdbc, "alleggerita-vuota");
        UUID run = session(athlete);

        assertThatThrownBy(() -> eases.remember(athlete, run, null, null, new BigDecimal("6"), null))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private int rows(UUID session) {
        return jdbc.queryForObject("SELECT count(*) FROM planned_session_eases WHERE session_id = ?", Integer.class,
                session);
    }

    private UUID session(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', current_date)",
                id, athlete);
        return id;
    }
}
