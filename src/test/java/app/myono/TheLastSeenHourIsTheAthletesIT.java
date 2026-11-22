package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * <b>L'ultimo accesso è quello dell'atleta, non di un messaggio che l'app manda da sola</b> (Luca, 22/11, sulla pagina
 * «Utenti»: <i>«Due persone entrambe alle 20:03? Verifica sia corretto o un errore»</i>). V247 riempiva l'ora per gli
 * account di prima con l'ultima riga del registro delle chiamate, compresa la chiusura della giornata delle 20:00 che
 * scrive l'app; V248 la ricalcola senza le chiamate che l'atleta non fa (corsia «service:», embedding, controlli, note).
 */
@RequiresDocker
class TheLastSeenHourIsTheAthletesIT extends DatabaseIntegrationTestBase {

    @Test
    @DisplayName("V248: l'ora delle 20:03 di un messaggio della sera lascia il posto all'ultima domanda vera, o al vuoto")
    void theEveningMessageIsNotAnAccess() throws Exception {
        String database = "v248_" + Long.toHexString(System.nanoTime());
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement create = admin.createStatement()) {
            create.execute("CREATE DATABASE " + database);
        }
        String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
        try {
            Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("246").load()
                    .migrate();
            JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(url, POSTGRES.getUsername(),
                    POSTGRES.getPassword()));
            Instant evening = Instant.parse("2026-11-22T19:03:00Z");
            Instant question = Instant.parse("2026-11-20T08:15:00Z");

            UUID asked = ItUsers.insert(db, "ha-chiesto");
            call(db, asked, "chat", question);
            call(db, asked, "service:day-bookends", evening);
            UUID silent = ItUsers.insert(db, "solo-sera");
            call(db, silent, "service:day-bookends", evening);

            Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("247").load()
                    .migrate();
            assertThat(seen(db, silent)).as("il difetto: V247 prendeva l'ora del messaggio della sera").isEqualTo(evening);

            // Un accesso vero dopo V247 non si tocca.
            UUID back = ItUsers.insert(db, "tornato");
            Instant now = Instant.now().plusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
            db.update("UPDATE users SET last_seen_at = ? WHERE id = ?", Timestamp.from(now), back);

            Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("248").load()
                    .migrate();

            assertThat(seen(db, asked)).as("l'ultima domanda vera, non il messaggio della sera").isEqualTo(question);
            assertThat(seen(db, silent)).as("solo messaggi dell'app: nessun accesso registrato").isNull();
            assertThat(seen(db, back)).as("un accesso dopo V247 resta").isEqualTo(now);
        } finally {
            try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                    POSTGRES.getPassword()); Statement drop = admin.createStatement()) {
                drop.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
            }
        }
    }

    private static void call(JdbcTemplate db, UUID user, String feature, Instant at) {
        db.update("INSERT INTO ai_calls (id, user_id, feature, created_at) VALUES (?, ?, ?, ?)", UUID.randomUUID(), user,
                feature, Timestamp.from(at));
    }

    private static Instant seen(JdbcTemplate db, UUID user) {
        Timestamp at = db.queryForObject("SELECT last_seen_at FROM users WHERE id = ?", Timestamp.class, user);
        return at == null ? null : at.toInstant();
    }
}
