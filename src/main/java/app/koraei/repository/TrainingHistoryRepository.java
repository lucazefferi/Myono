package app.koraei.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.dto.HistoryRow;

/**
 * The athlete's whole training history, both tables at once.
 *
 * <p>A {@code UNION ALL} rather than two queries merged in Java, because the page has to be exact.
 * Reading twenty rows from each table and keeping the newest twenty gives the right first page and
 * the wrong second one: whichever table supplied more of page one has already been over-read, and
 * the offsets no longer line up. Letting PostgreSQL order the union and apply {@code LIMIT/OFFSET}
 * is both correct at every page and one round trip.
 *
 * <p>The columns are cast into a single shape by the query itself, so the two branches have the
 * same arity and types and the mapper does not have to know which one produced a row beyond the
 * {@code kind} discriminator it selects.
 *
 * <p><b>Both branches filter on user_id and it is always a bound parameter.</b> A union is exactly
 * the shape where a missing predicate on one side hands one athlete another's workouts, so the two
 * {@code WHERE} clauses are the first thing to check when reading this.
 */
@Repository
public class TrainingHistoryRepository {

    /**
     * Both kinds of workout, newest first.
     *
     * <p>Gym sets are counted in a correlated subquery per session. That is one small index scan a
     * row over a page of twenty, which is cheaper than joining and grouping the whole union — and
     * it keeps the two branches independent, so neither has to carry the other's columns.
     */
    private static final String PAGE = """
            SELECT kind, id, started_at, label, sport, distance_km, duration_min,
                   sets_done, sets_total, in_progress
            FROM (
                SELECT 'GYM' AS kind,
                       s.id,
                       s.started_at,
                       s.plan_name AS label,
                       NULL::varchar AS sport,
                       NULL::numeric AS distance_km,
                       CASE WHEN s.finished_at IS NULL THEN NULL
                            ELSE (EXTRACT(EPOCH FROM (s.finished_at - s.started_at)) / 60)::int
                       END AS duration_min,
                       (SELECT count(*) FROM workout_set_logs l
                         JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                        WHERE n.session_id = s.id AND l.completed)::int AS sets_done,
                       (SELECT count(*) FROM workout_set_logs l
                         JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                        WHERE n.session_id = s.id)::int AS sets_total,
                       (s.finished_at IS NULL) AS in_progress
                  FROM workout_sessions s
                 WHERE s.user_id = ?

                UNION ALL

                SELECT 'ACTIVITY' AS kind,
                       a.id,
                       a.start_time AS started_at,
                       a.title AS label,
                       a.sport_type AS sport,
                       (a.distance_m / 1000.0) AS distance_km,
                       (a.duration_s / 60) AS duration_min,
                       NULL::int AS sets_done,
                       NULL::int AS sets_total,
                       false AS in_progress
                  FROM activities a
                 WHERE a.user_id = ?
            ) history
            ORDER BY started_at DESC
            LIMIT ? OFFSET ?
            """;

    private static final String COUNT = """
            SELECT (SELECT count(*) FROM workout_sessions WHERE user_id = ?)
                 + (SELECT count(*) FROM activities WHERE user_id = ?)
            """;

    private final JdbcTemplate jdbc;

    public TrainingHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<HistoryRow> findPage(UUID userId, int limit, int offset) {
        return jdbc.query(PAGE, TrainingHistoryRepository::toRow, userId, userId, limit, offset);
    }

    public long count(UUID userId) {
        Long total = jdbc.queryForObject(COUNT, Long.class, userId, userId);
        return total == null ? 0 : total;
    }

    private static HistoryRow toRow(ResultSet rs, int rowNumber) throws SQLException {
        return new HistoryRow(
                HistoryRow.Kind.valueOf(rs.getString("kind")),
                rs.getObject("id", UUID.class),
                rs.getTimestamp("started_at").toInstant(),
                rs.getString("label"),
                rs.getString("sport"),
                nullableDouble(rs, "distance_km"),
                nullableInt(rs, "duration_min"),
                nullableInt(rs, "sets_done"),
                nullableInt(rs, "sets_total"),
                rs.getBoolean("in_progress"));
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
