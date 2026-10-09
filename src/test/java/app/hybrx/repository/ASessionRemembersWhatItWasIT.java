package app.hybrx.repository;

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

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.repository.PlannedSessionEaseRepository.Ease;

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
    @Autowired
    private PlannedSessionRepository planned;

    @Test
    @DisplayName("i km di prima e di dopo tornano, e un secondo alleggerimento riscrive la stessa riga")
    void kmComeBackAndASecondEaseRewritesTheRow() {
        UUID athlete = ItUsers.insert(jdbc, "alleggerita-km");
        UUID run = session(athlete);

        eases.remember(athlete, run, new BigDecimal("8.0"), null, new BigDecimal("6.4"), null);
        assertThat(eases.of(athlete, List.of(run))).containsExactly(
                Map.entry(run, new Ease(new BigDecimal("8.0"), null, new BigDecimal("6.4"), null)));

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

        assertThat(eases.of(athlete, List.of(hyrox)).get(hyrox)).isEqualTo(new Ease(null, (short) 60, null, (short) 45));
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

    /**
     * La seduta letta con la riga sa com'era prima (10/10, la home che diceva «non eseguire le ripetute» sopra le ripetute
     * alleggerite): i km di prima finche' la seduta e' ancora com'era dopo, e niente quando l'atleta l'ha cambiata a mano -
     * la stessa regola di {@code Ease.holdsFor}, scritta nella formula dell'entita'.
     */
    @Test
    @DisplayName("la seduta letta sa i km di prima, finche' e' ancora com'era dopo")
    void theSessionKnowsItWasEased() {
        UUID athlete = ItUsers.insert(jdbc, "alleggerita-letta");
        UUID run = session(athlete);
        jdbc.update("UPDATE planned_sessions SET distance_km = 6 WHERE id = ?", run);
        assertThat(planned.findByIdAndUserId(run, athlete).orElseThrow().getEasedFromKm()).isNull();

        eases.remember(athlete, run, new BigDecimal("8.0"), null, new BigDecimal("6.0"), null);
        assertThat(planned.findByIdAndUserId(run, athlete).orElseThrow().getEasedFromKm()).isEqualByComparingTo("8");

        jdbc.update("UPDATE planned_sessions SET distance_km = 7 WHERE id = ?", run);
        assertThat(planned.findByIdAndUserId(run, athlete).orElseThrow().getEasedFromKm())
                .as("cambiata a mano: e' la sua seduta nuova").isNull();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private UUID session(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', current_date)",
                id, athlete);
        return id;
    }
}
