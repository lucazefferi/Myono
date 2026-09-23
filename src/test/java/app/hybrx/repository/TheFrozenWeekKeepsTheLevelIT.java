package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.AthleteDiscipline;

/**
 * La settimana congelata si legge, con il livello dell'atleta, su PostgreSQL vero.
 *
 * <p>S-037: con una riga in {@code week_targets} per la settimana in corso - cioè appena un atleta
 * cambiava i bersagli da martedì in poi - {@code findForWeek} lanciava «The column name years_training
 * was not found in this ResultSet», e la home rispondeva 500 fino al lunedì. Un mock non l'avrebbe
 * mai visto: la query va eseguita.
 */
@SpringBootTest
@RequiresDocker
class TheFrozenWeekKeepsTheLevelIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 21);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserDisciplineRepository disciplines;

    private UUID athlete;

    @BeforeEach
    void anAthleteWhoChangedTheirTargetsOnWednesday() {
        jdbc.update("DELETE FROM users");
        athlete = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, display_name, created_at)
                VALUES (?, ?, 'x', 'Atleta', now())
                """, athlete, "week-" + athlete + "@example.com");
        jdbc.update("""
                INSERT INTO user_disciplines (user_id, discipline, weekly_km, weekly_sessions,
                                              years_training, pace_1k_s_km, best_squat_kg)
                VALUES (?, 'RUNNING', 30, 4, 5, 240, 100.0)
                """, athlete);
        jdbc.update("""
                INSERT INTO week_targets (user_id, week_monday, discipline, weekly_km, weekly_sessions)
                VALUES (?, ?, 'RUNNING', 20, 3)
                """, athlete, java.sql.Date.valueOf(MONDAY));
    }

    @Test
    @DisplayName("i bersagli della settimana dallo scatto, il livello dalla disciplina di adesso")
    void theFrozenWeekReads() {
        List<AthleteDiscipline> week = disciplines.findForWeek(athlete, MONDAY);

        assertThat(week).hasSize(1);
        AthleteDiscipline running = week.get(0);
        assertThat(running.weeklySessions()).as("lo scatto, non il valore di adesso").isEqualTo(3);
        assertThat(running.weeklyKm()).isEqualByComparingTo(new BigDecimal("20"));
        assertThat(running.level().yearsTraining()).isEqualTo(5);
        assertThat(running.level().paceOneKm()).isEqualTo(240);
    }
}
