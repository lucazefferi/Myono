package app.hybrx;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Una riga in ogni tabella per l'atleta A, e qualcuna per lo spettatore B: il fixture di
 * {@code account-deletion/one-row-per-table.sql}.
 *
 * <p>Due prove lo leggono, e le due domande sono lo specchio l'una dell'altra: dopo la cancellazione
 * non resta niente di A ({@link ThePasswordDeletesEverythingIT}), e nell'export c'è tutto di A e
 * niente di B ({@code AnAthletesDataLeavesWholeIT}). Una tabella nuova aggiunge la sua riga una volta,
 * e vale per tutte e due.
 */
final class AccountFixture {

    private AccountFixture() {
    }

    /** Il fixture, con i segnaposti sostituiti: un'istruzione per volta, come la scrive il file. */
    static void seed(JdbcTemplate jdbc, UUID a, UUID b, String email, String mark) throws IOException {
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
