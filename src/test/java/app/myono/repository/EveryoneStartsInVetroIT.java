package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.LookStyle;
import app.myono.service.UserService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Tutti in Vetro (V299, Luca 23/12: «imposta vetro come tema predefinito [...] se utente cambia tema ovviamente deve rimanere
 * memorizzato»), sul PostgreSQL vero: un account nuovo nasce in Vetro, uno in Bento ci passa con la migrazione, e chi dopo sceglie
 * Bento ci resta, anche quando l'applicazione riparte. Dal 16/12 al 23/12 si nasceva in Bento (V294).
 */
@SpringBootTest
@RequiresDocker
class EveryoneStartsInVetroIT extends DatabaseIntegrationTestBase {

    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V299__vetro_for_everyone.sql");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserService users;
    @Autowired private Flyway flyway;

    @Test
    @DisplayName("si nasce in Vetro, chi era in Bento ci passa una volta, e chi sceglie Bento dopo ci resta")
    void everyoneInVetroAndTheChoiceStays() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "vetro");
        assertThat(style(athlete)).as("un account nuovo").isEqualTo("galassia");

        jdbc.update("UPDATE users SET preferred_style = 'bento' WHERE id = ?", athlete);
        String move = "UPDATE users SET preferred_style = 'galassia' WHERE preferred_style = 'bento'";
        assertThat(Files.readString(MIGRATION, StandardCharsets.UTF_8)).contains(move + ";");
        jdbc.update(move + " AND id = ?", athlete);
        assertThat(style(athlete)).as("un account che era in Bento, dopo la migrazione").isEqualTo("galassia");

        users.updateAppearance(athlete, null, LookStyle.BENTO);
        assertThat(flyway.migrate().migrationsExecuted).as("al riavvio la migrazione non riparte").isZero();
        assertThat(style(athlete)).as("la scelta di chi rimette Bento").isEqualTo("bento");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private String style(UUID athlete) {
        return jdbc.queryForObject("SELECT preferred_style FROM users WHERE id = ?", String.class, athlete);
    }
}
