package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * V245 su un database con gli account di prima (Luca, 22/11: la nota «[22/11, dopo]» della 2026-11-22 (10)): il mese dei
 * Gratuito che ci sono parte dal giorno del deploy, perché contato dall'iscrizione la spesa dell'AI di prima, quando nessun
 * tetto in euro c'era, li fermava dal primo minuto. Quindi la migrazione scrive {@code plan_since} a ogni riga che c'è, e
 * {@code AthletePlans} fa partire il mese del Gratuito dal più tardi fra quello, la fine della prova e l'iscrizione.
 *
 * <p>Su un database suo, nello stesso PostgreSQL delle altre IT: le migrazioni fino a V244, un account come quelli di
 * produzione, poi V245. Il database comune ha già tutte le migrazioni, e un account inserito dopo non dice niente.
 */
@RequiresDocker
class TheExistingAccountsStartTheirMonthAtTheDeployIT extends DatabaseIntegrationTestBase {

    @Test
    @DisplayName("V245 dà a ogni account che c'era il giorno del deploy come inizio del mese")
    void theMonthStartsAtTheDeploy() throws Exception {
        String database = "v245_" + Long.toHexString(System.nanoTime());
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement create = admin.createStatement()) {
            create.execute("CREATE DATABASE " + database);
        }
        String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
        try {
            Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("244").load()
                    .migrate();
            org.springframework.jdbc.core.JdbcTemplate db = new org.springframework.jdbc.core.JdbcTemplate(
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(url, POSTGRES.getUsername(),
                            POSTGRES.getPassword()));
            UUID earlier = ItUsers.insert(db, "prima-del-deploy");
            Instant joined = Instant.parse("2026-01-10T10:00:00Z");
            db.update("UPDATE users SET created_at = ? WHERE id = ?", java.sql.Timestamp.from(joined), earlier);
            Instant before = Instant.now().minusSeconds(5);

            Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("245").load()
                    .migrate();

            java.util.Map<String, Object> row = db.queryForMap(
                    "SELECT plan, plan_since, trial_owed FROM users WHERE id = ?", earlier);
            assertThat(row.get("plan")).isEqualTo("FREE");
            assertThat(row.get("plan_since")).as("il giorno del deploy, non vuoto").isNotNull();
            assertThat(((java.sql.Timestamp) row.get("plan_since")).toInstant()).isAfter(before).isAfter(joined);
            assertThat(row.get("trial_owed")).as("e la prova non gli spetta").isEqualTo(false);
        } finally {
            try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                    POSTGRES.getPassword()); Statement drop = admin.createStatement()) {
                drop.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
            }
        }
    }
}
