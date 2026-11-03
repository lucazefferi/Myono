package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.AthleteResult;
import app.hybrx.model.SportType;

/**
 * Le due letture e scritture della proposta del passo dal test (03/11, `TestCalibration`) su PostgreSQL:
 * {@link AthleteResultRepository#testsSince} legge i risultati dei test dell'atleta dalla data in poi, il più recente per
 * primo, e non quelli delle gare né di un altro atleta; {@link UserDisciplineRepository#setPace} scrive il passo nella colonna
 * della disciplina, e solo in quella riga.
 */
@SpringBootTest
@RequiresDocker
class ATestResultIsReadForItsPaceIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AthleteResultRepository results;
    @Autowired private UserDisciplineRepository disciplines;

    private void result(UUID athlete, String kind, LocalDate day, int seconds) {
        UUID event = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, ?, 'Test')",
                event, athlete, day, kind);
        jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, sport, duration_s, distance_m)"
                + " VALUES (?, ?, ?, ?, 'RUNNING', ?, 5000)", UUID.randomUUID(), athlete, event, day, seconds);
    }

    @Test
    @DisplayName("i test dell'atleta dalla data in poi, il più recente per primo; non le gare, non gli altri")
    void theTestsSince() {
        UUID athlete = ItUsers.insert(jdbc, "test-del-passo");
        UUID other = ItUsers.insert(jdbc, "test-di-un-altro-passo");
        LocalDate today = LocalDate.now();
        result(athlete, "TEST", today.minusDays(2), 1421);
        result(athlete, "TEST", today.minusDays(8), 1450);
        result(athlete, "TEST", today.minusDays(40), 1500);
        result(athlete, "RACE", today.minusDays(1), 2861);
        result(other, "TEST", today.minusDays(1), 1300);

        assertThat(results.testsSince(athlete, today.minusDays(24))).extracting(AthleteResult::getDurationSeconds)
                .containsExactly(1421, 1450);
    }

    @Test
    @DisplayName("il passo dichiarato, nella colonna della disciplina e solo nella sua riga")
    void thePaceIsWritten() {
        UUID athlete = ItUsers.insert(jdbc, "passo-scritto");
        jdbc.update("INSERT INTO user_disciplines (user_id, discipline, pace_1k_s_km, created_at) VALUES (?, 'RUNNING', 270, now())", athlete);
        jdbc.update("INSERT INTO user_disciplines (user_id, discipline, pace_100m_s, created_at) VALUES (?, 'SWIMMING', 105, now())", athlete);

        assertThat(disciplines.setPace(athlete, SportType.RUNNING, 265)).isEqualTo(1);
        assertThat(disciplines.setPace(athlete, SportType.SWIMMING, 103)).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT pace_1k_s_km FROM user_disciplines WHERE user_id = ? AND discipline = 'RUNNING'",
                Integer.class, athlete)).isEqualTo(265);
        assertThat(jdbc.queryForObject("SELECT pace_100m_s FROM user_disciplines WHERE user_id = ? AND discipline = 'SWIMMING'",
                Integer.class, athlete)).isEqualTo(103);
    }
}
