package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * V217 e le due query della carta di benvenuto (07/11): un account nuovo la vede senza «L'ho già fatto», uno che c'era il
 * giorno della migrazione con; spenta una volta, resta spenta, e l'istante è quello del primo gesto.
 */
@SpringBootTest
@RequiresDocker
class TheWelcomeIsShownOnceIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private WelcomeRepository welcomes;

    @Test
    @DisplayName("nuovo senza «L'ho già fatto», di prima con; spenta resta spenta")
    void shownUntilDone() throws Exception {
        UUID member = ItUsers.insert(jdbc, "benvenuto-prima");
        // Il giorno della migrazione: gli account che ci sono diventano «di prima». Si rifà il suo UPDATE su questo solo.
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V217__the_welcome.sql"), StandardCharsets.UTF_8);
        assertThat(sql).contains("UPDATE users SET welcome_was_member = TRUE;");
        jdbc.update("UPDATE users SET welcome_was_member = TRUE WHERE id = ?", member);
        UUID fresh = ItUsers.insert(jdbc, "benvenuto-nuovo");

        assertThat(welcomes.pending(member)).contains(true);
        assertThat(welcomes.pending(fresh)).as("un account nuovo parte da «non era iscritto»").contains(false);

        welcomes.done(fresh);
        var first = jdbc.queryForObject("SELECT welcome_done_at FROM users WHERE id = ?", java.sql.Timestamp.class, fresh);
        welcomes.done(fresh);
        assertThat(welcomes.pending(fresh)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT welcome_done_at FROM users WHERE id = ?", java.sql.Timestamp.class, fresh))
                .as("il primo gesto resta").isEqualTo(first);
        assertThat(welcomes.pending(member)).as("l'altro atleta non si tocca").contains(true);
        assertThat(welcomes.pending(UUID.randomUUID())).isEmpty();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", member, fresh);
    }
}
