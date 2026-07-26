package app.koraei.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Cross-athlete queries used by the nightly batch.
 *
 * <p>Deliberately narrow. Every other repository is tenant-scoped by design; this one answers
 * "who trained recently?" across all athletes, which only a scheduled job has any business
 * asking. Keeping it in one small class makes that exception visible rather than hidden among
 * ordinary queries.
 */
@Repository
public class UserActivitySummaryRepository {

    private final JdbcTemplate jdbc;

    public UserActivitySummaryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Athletes with at least one activity since the given moment.
     *
     * @return their ids; the batch then works one athlete at a time, each through the normal
     *     tenant-scoped services
     */
    public List<UUID> findActiveSince(Instant since) {
        return jdbc.queryForList("""
                SELECT DISTINCT user_id
                FROM activities
                WHERE start_time >= ?
                """, UUID.class, java.sql.Timestamp.from(since));
    }
}
