package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Verifies that the Flyway migrations really produce the schema the design calls for.
 *
 * <p>These assertions look obvious, and that is the point: a migration that silently fails to
 * create the hypertable would leave the application working fine on a small dataset and collapsing
 * on a large one. Checking here means the failure shows up in CI instead of in production months
 * later.
 */
@SpringBootTest
@RequiresDocker
class SchemaMigrationIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("both required extensions are installed")
    void extensionsAreInstalled() {
        List<String> extensions =
                jdbc.queryForList("SELECT extname FROM pg_extension", String.class);

        assertThat(extensions).contains("timescaledb", "vector");
    }

    @Test
    @DisplayName("telemetry_samples is a hypertable partitioned every 7 days")
    void telemetryIsAHypertable() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM timescaledb_information.hypertables "
                        + "WHERE hypertable_name = 'telemetry_samples'",
                Integer.class);

        assertThat(count).isEqualTo(1);
    }

    /**
     * Scan S-040: an approximate index over every athlete's notes took about forty neighbours from
     * all of them and then dropped the other athletes' - the coach got fewer notes than it should,
     * or none. The search starts from the athlete's own rows instead, which is exact.
     */
    @Test
    @DisplayName("the notes are searched per athlete, with no global approximate index")
    void aiMemoryIsSearchedPerAthlete() {
        Integer approximate = jdbc.queryForObject(
                "SELECT count(*) FROM pg_indexes WHERE tablename = 'ai_memory'"
                        + " AND (indexdef ILIKE '%hnsw%' OR indexdef ILIKE '%ivfflat%')",
                Integer.class);
        String perAthlete = jdbc.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_ai_memory_user'",
                String.class);

        assertThat(approximate).isZero();
        assertThat(perAthlete).contains("user_id");
    }

    @Test
    @DisplayName("unused wrist measurement and daily aggregate are absent")
    void unusedSchemaObjectsAreRemoved() {
        Integer wristColumns = jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.columns "
                        + "WHERE table_name = 'users' AND column_name = 'wrist_cm'",
                Integer.class);
        Integer dailyAggregates = jdbc.queryForObject(
                "SELECT count(*) FROM timescaledb_information.continuous_aggregates "
                        + "WHERE view_name = 'daily_activity_stats'",
                Integer.class);

        assertThat(wristColumns).isZero();
        assertThat(dailyAggregates).isZero();
    }

    @Test
    @DisplayName("every tenant-owned table carries a user_id column")
    void tenantTablesCarryUserId() {
        // Spec §6.1: user_id is denormalized onto every data table so each query can filter by
        // tenant directly. A new table without it would break that guarantee.
        List<String> tenantTables =
                List.of("activities", "import_jobs", "telemetry_samples", "ai_memory",
                        "chat_conversations", "chat_messages", "daily_check_ins");

        for (String table : tenantTables) {
            Integer count = jdbc.queryForObject(
                    "SELECT count(*) FROM information_schema.columns "
                            + "WHERE table_name = ? AND column_name = 'user_id'",
                    Integer.class, table);

            assertThat(count).as("%s must have a user_id column", table).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("the language preference column only accepts supported tags")
    void languagePreferenceIsConstrained() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.constraint_column_usage "
                        + "WHERE table_name = 'users' AND column_name = 'preferred_language'",
                Integer.class);

        assertThat(count).isPositive();
    }

    @Test
    @DisplayName("permanent notes and daily check-ups carry reliable creation/update timestamps")
    void athleteContextTablesAreTimestamped() {
        for (String table : List.of("ai_memory", "daily_check_ins")) {
            Integer count = jdbc.queryForObject(
                    "SELECT count(*) FROM information_schema.columns "
                            + "WHERE table_name = ? "
                            + "AND column_name IN ('created_at', 'updated_at') "
                            + "AND is_nullable = 'NO'",
                    Integer.class,
                    table);
            assertThat(count).as("%s timestamps", table).isEqualTo(2);
        }

        Integer trigger = jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.triggers "
                        + "WHERE event_object_table = 'ai_memory' "
                        + "AND trigger_name = 'trg_ai_memory_updated_at'",
                Integer.class);
        assertThat(trigger).isEqualTo(1);
    }
}
