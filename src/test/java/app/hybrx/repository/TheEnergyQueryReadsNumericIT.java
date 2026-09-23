package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * La query dell'energia di oggi legge distanza e dislivello, che sono NUMERIC, su un database vero.
 *
 * <p><b>Segnalato dalla home in produzione:</b> <i>«conversion to class java.lang.Double from numeric
 * not supported»</i>, per chiunque avesse un allenamento oggi. La lettura era
 * {@code rs.getObject(col, Double.class)}, che il driver di PostgreSQL non fa su una colonna
 * NUMERIC; le prove del servizio passavano perché il repository era un mock. Solo una query su un
 * PostgreSQL vero lo trova.
 */
@SpringBootTest
@RequiresDocker
class TheEnergyQueryReadsNumericIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;

    @Test
    @DisplayName("una corsa di oggi con distanza e dislivello si legge, e i numeri arrivano")
    void aRunWithDistanceAndClimbIsRead() {
        jdbc.update("DELETE FROM users");
        UUID athlete = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, display_name, created_at)
                VALUES (?, ?, 'x', 'Atleta', now())
                """, athlete, "energia-" + athlete + "@example.com");
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, distance_m, elevation_gain_m)
                VALUES (?, ?, 'STRAVA', ?, now(), 'RUNNING', 3600, 10000.5, 150.0)
                """, UUID.randomUUID(), athlete, UUID.randomUUID().toString());

        var rows = activities.energySince(athlete, Instant.now().minusSeconds(86_400));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).distanceMeters()).isEqualTo(10000.5);
        assertThat(rows.get(0).elevationGainMeters()).isEqualTo(150.0);
    }
}
