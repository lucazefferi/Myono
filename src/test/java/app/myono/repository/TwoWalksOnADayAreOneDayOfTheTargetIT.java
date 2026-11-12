package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * Due allenamenti dello stesso tipo in un giorno sono un giorno del bersaglio (scan, giro 3, S-167).
 *
 * <p>La regola dell'atleta - «più allenamenti dello stesso tipo in un giorno contano come uno ma non
 * devono fondersi» - la seguiva la percentuale della settimana e non la barra per disciplina, che
 * contava le righe: due camminate di lunedì erano un giorno sulla percentuale e due sedute sulla
 * barra, sulla stessa home. Ora la riga porta tutti e due i numeri: le sedute per il «2 ×» e i
 * giorni per il bersaglio.
 */
@SpringBootTest
@RequiresDocker
class TwoWalksOnADayAreOneDayOfTheTargetIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ActivityQueryRepository activities;

    @Test
    @DisplayName("mattina e sera dello stesso lunedì: due sedute, un giorno")
    void twoWalksOneDay() {
        UUID athlete = ItUsers.insert(jdbc, "due-camminate");
        LocalDate monday = LocalDate.now(ROME).with(DayOfWeek.MONDAY).minusWeeks(1);
        walk(athlete, monday, 8);
        walk(athlete, monday, 19);

        var week = activities.weeklyVolumesBySport(athlete, 2, ROME, List.of("WALKING")).stream()
                .filter(row -> row.sessions() > 0).findFirst().orElseThrow();

        assertThat(week.sessions()).isEqualTo(2);
        assertThat(week.days()).isEqualTo(1);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private void walk(UUID athlete, LocalDate day, int hour) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id, distance_m)
                VALUES (?, ?, ?, 'WALKING', 'Camminata', 'MANUAL', ?, 3000)""",
                id, athlete, java.sql.Timestamp.from(day.atTime(hour, 0).atZone(ROME).toInstant()), id.toString());
    }
}
