package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every {@code ALTER TABLE} in a migration must name a table some migration actually creates.
 *
 * <p>Written after a migration altered {@code workout_exercise_logs} — a table that does not exist;
 * the entity is stored in {@code workout_exercise_notes}. Nothing caught it before deploy: the unit
 * tests do not touch a database, and the integration one needs Docker and does not run on every
 * build. The migration failed on the production Postgres, and with {@code ddl-auto=validate} the
 * application would not start at all — a whole outage from one wrong table name.
 *
 * <p>This reads the migrations as text, with no database, so it runs on every build. It cannot prove
 * a column is right, but it makes "alter a table that was never created" impossible to merge.
 */
class MigrationTableReferencesTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    private static final Pattern CREATE =
            Pattern.compile("create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?([a-z_][a-z0-9_]*)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern RENAME =
            Pattern.compile("alter\\s+table\\s+(?:if\\s+exists\\s+)?[a-z_][a-z0-9_]*\\s+rename\\s+to\\s+([a-z_][a-z0-9_]*)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern ALTER =
            Pattern.compile("alter\\s+table\\s+(?:if\\s+exists\\s+)?([a-z_][a-z0-9_]*)",
                    Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("no migration alters a table that no migration creates")
    void everyAlteredTableIsCreatedSomewhere() throws IOException {
        String allSql = readAllMigrations();

        Set<String> known = new LinkedHashSet<>();
        for (Matcher m = CREATE.matcher(allSql); m.find(); ) {
            known.add(m.group(1).toLowerCase());
        }
        for (Matcher m = RENAME.matcher(allSql); m.find(); ) {
            known.add(m.group(1).toLowerCase());
        }

        Set<String> altered = new LinkedHashSet<>();
        for (Matcher m = ALTER.matcher(allSql); m.find(); ) {
            altered.add(m.group(1).toLowerCase());
        }

        assertThat(altered)
                .as("tables that some ALTER TABLE names but no CREATE TABLE ever creates")
                .allSatisfy(table -> assertThat(known)
                        .as("ALTER TABLE %s, but no migration creates it", table)
                        .contains(table));
    }

    private static String readAllMigrations() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            List<Path> sql = files.filter(p -> p.toString().endsWith(".sql")).sorted().toList();
            StringBuilder all = new StringBuilder();
            for (Path file : sql) {
                all.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
            }
            return all.toString();
        }
    }
}
