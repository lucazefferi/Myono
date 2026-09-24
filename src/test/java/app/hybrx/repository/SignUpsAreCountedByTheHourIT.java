package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * Il tetto delle iscrizioni conta gli account dell'ultima ora, su PostgreSQL (giro 3, GDPR-2).
 *
 * <p>Tre account: due appena aperti e uno di due ore fa. Dall'ora scorsa se ne contano due, di
 * qualunque stato: un account in attesa di attivazione è proprio quello che il tetto limita.
 */
@SpringBootTest
@RequiresDocker
class SignUpsAreCountedByTheHourIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserAccountRepository users;

    @Test
    @DisplayName("gli account dell'ultima ora, e non quelli di prima")
    void theLastHourIsCounted() {
        Instant anHourAgo = Instant.now().minus(Duration.ofHours(1));
        long before = users.countCreatedSince(anHourAgo);
        ItUsers.insert(jdbc, "signup-now");
        UUID pending = ItUsers.insert(jdbc, "signup-pending");
        jdbc.update("UPDATE users SET account_status = 'PENDING' WHERE id = ?", pending);
        UUID old = ItUsers.insert(jdbc, "signup-old");
        jdbc.update("UPDATE users SET created_at = now() - interval '2 hours' WHERE id = ?", old);

        assertThat(users.countCreatedSince(anHourAgo) - before).isEqualTo(2);
    }
}
