package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * Il tetto dei dieci infortuni conta solo quelli aperti, e solo dell'atleta (25/09, scan S-237):
 * uno guarito resta nello storico e non toglie posto, uno di un altro atleta non esiste.
 */
@SpringBootTest
@RequiresDocker
class OnlyOpenInjuriesCountIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AthleteInjuryRepository injuries;

    @Test
    @DisplayName("due aperti e uno guarito sono due; quelli di un altro atleta non contano")
    void onlyTheOpenOnesOfTheAthlete() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "hurt");
        UUID other = app.myono.ItUsers.insert(jdbc, "other");
        injury(athlete, "Ginocchio", null);
        injury(athlete, "Polpaccio", null);
        injury(athlete, "Spalla", "2026-09-01");
        injury(other, "Caviglia", null);

        assertThat(injuries.countByUserIdAndResolvedOnIsNull(athlete)).isEqualTo(2);
    }

    private void injury(UUID athlete, String name, String resolvedOn) {
        jdbc.update("""
                INSERT INTO athlete_injuries (id, user_id, name, started_on, resolved_on)
                VALUES (?, ?, ?, DATE '2026-08-01', CAST(? AS DATE))
                """, UUID.randomUUID(), athlete, name, resolvedOn);
    }
}
