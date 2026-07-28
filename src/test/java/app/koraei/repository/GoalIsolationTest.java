package app.koraei.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * No query against a goal can be written without naming whose goal it is.
 *
 * <p>Tenant isolation in this application is not enforced by a framework — there is no row-level
 * security policy and no automatic filter. It holds because every query carries the athlete's id,
 * and that is a property of the code somebody has to keep true. A {@code SELECT goal FROM user_goals}
 * with no {@code WHERE} would compile, pass every other test, and return the whole table.
 *
 * <p>Reading the SQL is the point. An integration test proves the queries that exist today are safe;
 * this proves the next one cannot quietly not be, which is the property that matters when somebody
 * adds a finder six months from now.
 */
class GoalIsolationTest {

    private static final Path REPOSITORY =
            Path.of("src/main/java/app/koraei/repository/UserGoalRepository.java");

    /** Every SQL statement in the file: text blocks, and ordinary strings that start a statement. */
    private static final Pattern STATEMENT = Pattern.compile(
            "\"\"\"(.*?)\"\"\"|\"((?:SELECT|INSERT|UPDATE|DELETE)[^\"]*)\"",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("every statement about goals names an athlete")
    void everyStatementIsScopedToOneAthlete() throws IOException {
        List<String> unscoped = new ArrayList<>();

        Matcher matcher = STATEMENT.matcher(Files.readString(REPOSITORY, StandardCharsets.UTF_8));
        while (matcher.find()) {
            String sql = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            String flat = sql.replaceAll("\\s+", " ").strip();
            if (!flat.isEmpty() && !flat.toLowerCase().contains("user_id")) {
                unscoped.add(flat);
            }
        }

        assertThat(unscoped)
                .as("these reach the goals table without naming an athlete; add user_id to them")
                .isEmpty();
    }

    /** A scan that found no SQL would pass by finding nothing, which proves nothing. */
    @Test
    @DisplayName("the scan actually finds the statements")
    void theScanSeesTheSql() throws IOException {
        Matcher matcher = STATEMENT.matcher(Files.readString(REPOSITORY, StandardCharsets.UTF_8));
        int found = 0;
        while (matcher.find()) {
            found++;
        }
        // A select, a delete and an insert.
        assertThat(found).isGreaterThanOrEqualTo(3);
    }
}
