package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.hybrx.service.GdprService;

/**
 * Cancellare l'account, su un database vero: dopo, dell'atleta non resta niente, e dell'altro tutto.
 *
 * <p>La garanzia più importante per un atleta - «i miei dati sono stati cancellati?» - era tenuta da
 * una scansione del testo delle migrazioni ({@code EveryTableGoesWithTheAccountTest}), e il suo
 * commento diceva che «la prova vera esiste dove c'è Docker»: non esisteva (scan, giro 3, S-177).
 * Qui c'è: una riga in ogni tabella per l'atleta A, qualcuna per lo spettatore B, la cancellazione
 * vera con la password vera, e poi due domande. Nessuna riga con lo {@code user_id} di A, in nessuna
 * tabella; e il marcatore di A in nessuna colonna di testo di nessuna tabella - che prende anche le
 * tabelle figlie senza {@code user_id}, i dispositivi ricordati per email e le ricevute di Strava.
 */
@SpringBootTest
@RequiresDocker
class ThePasswordDeletesEverythingIT extends DatabaseIntegrationTestBase {

    /**
     * Le tabelle senza {@code user_id}: l'account stesso, le figlie, che cadono con la madre, e le tre che non sono di
     * un atleta per colonna. Una tabella nuova senza {@code user_id} deve stare qui, con la sua riga
     * nel fixture: la prova lo chiede, così non resta fuori da tutte e due le domande.
     */
    private static final Set<String> WITHOUT_USER_ID = Set.of(
            "users", "flyway_schema_history", "strava_subscription", "persistent_logins", "provider_events",
            "training_plan_exercises", "training_plan_sets", "macro_cycle_feedback",
            "plan_proposal_sessions", "workout_exercise_notes", "workout_set_logs");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private GdprService gdpr;
    @Autowired
    private PasswordEncoder passwords;

    @Test
    @DisplayName("dopo la cancellazione non resta niente dell'atleta, in nessuna tabella e in nessun testo")
    void nothingOfTheAthleteIsLeft() throws IOException {
        String mark = "zz" + UUID.randomUUID().toString().substring(0, 8);
        String email = mark + ".atleta@example.test";
        UUID a = ItUsers.insert(jdbc, mark);
        UUID b = ItUsers.insert(jdbc, "spettatore");
        // L'indirizzo e il nome con il marcatore, e una password vera: la cancellazione la chiede.
        jdbc.update("UPDATE users SET email = ?, password_hash = ?, display_name = ? WHERE id = ?",
                email, passwords.encode("la-password"), mark, a);
        seed(a, b, email, mark);

        List<String> withUserId = jdbc.queryForList("""
                SELECT table_name FROM information_schema.columns
                 WHERE table_schema = 'public' AND column_name = 'user_id'""", String.class);
        for (String table : withUserId) {
            assertThat(countOf(table, a))
                    .as("%s ha uno user_id ma nessuna riga di A nel fixture: aggiungila in"
                            + " account-deletion/one-row-per-table.sql", table)
                    .isPositive();
        }
        Set<String> without = new TreeSet<>(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                 WHERE table_schema = 'public' AND table_type = 'BASE TABLE'""", String.class));
        without.removeAll(withUserId);
        assertThat(without).as("le tabelle senza user_id sono quelle elencate, con la loro riga nel fixture")
                .isEqualTo(new TreeSet<>(WITHOUT_USER_ID));
        int bActivities = countOf("activities", b);

        assertThat(gdpr.deleteAccount(a, "la-password")).isTrue();

        List<String> left = new ArrayList<>();
        for (String table : withUserId) {
            if (countOf(table, a) > 0) {
                left.add(table + ".user_id");
            }
        }
        for (Map<String, Object> column : jdbc.queryForList("""
                SELECT table_name, column_name FROM information_schema.columns
                 WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                   AND data_type IN ('text', 'character varying', 'jsonb', 'json')""")) {
            String table = (String) column.get("table_name");
            String name = (String) column.get("column_name");
            Integer n = jdbc.queryForObject("SELECT count(*) FROM \"%s\" WHERE \"%s\"::text ILIKE ?"
                    .formatted(table, name), Integer.class, "%" + mark + "%");
            if (n != null && n > 0) {
                left.add(table + "." + name);
            }
        }
        assertThat(left).as("righe o testo dell'atleta cancellato").isEmpty();
        assertThat(countOf("activities", b)).as("lo spettatore non perde niente").isEqualTo(bActivities)
                .isPositive();
        jdbc.update("DELETE FROM users WHERE id = ?", b);
    }

    private int countOf(String table, UUID athlete) {
        return jdbc.queryForObject("SELECT count(*) FROM \"%s\" WHERE user_id = ?".formatted(table),
                Integer.class, athlete);
    }

    /** Il fixture, con i segnaposti sostituiti: un'istruzione per volta, come la scrive il file. */
    private void seed(UUID a, UUID b, String email, String mark) throws IOException {
        String sql = Files.readString(Path.of("src/test/resources/account-deletion/one-row-per-table.sql"),
                StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
        sql = sql.replace("{A}", a.toString()).replace("{B}", b.toString())
                .replace("{EMAIL}", email).replace("{MARK}", mark)
                .replace("{STRAVA}", Long.toString(800_000_000L + (a.hashCode() & 0xffffff)));
        for (int i = 0; sql.contains("{ID"); i++) {
            sql = sql.replace("{ID" + i + "}", UUID.randomUUID().toString());
        }
        for (String statement : sql.split(";\\s*\\n")) {
            if (!statement.isBlank()) {
                jdbc.execute(statement);
            }
        }
    }
}
