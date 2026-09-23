package app.hybrx.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.hybrx.dto.HistoryRow;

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
     * The activity rows that are a gym session wearing a second hat.
     *
     * <p>Finishing a workout in the app writes a companion row into {@code activities}, so that an
     * hour of barbell work counts towards the weekly volume and the load figures like any other
     * training. It is the same workout twice, in two tables, on purpose.
     *
     * <p>Which the union happily listed twice. "Petto e tricipiti" appeared as a gym session and
     * again as a strength activity, on the history page and — worse — in the seven days of training
     * every coach prompt is now given, where it inflated what the athlete had actually done.
     *
     * <p>The session row wins: it has the set log, the notes and the coach's reading of them, and
     * its detail page is the one worth linking to. The companion is dropped.
     *
     * <p>Matched by existence rather than by {@code source = 'IN_APP'} alone, so a companion whose
     * session has been deleted still appears instead of vanishing from the history. Comparing
     * {@code s2.id::text} to the column, never the column cast to uuid: {@code external_id} also
     * holds Strava ids like "en-3", and casting those would fail the whole query.
     */
    private static final String HAS_A_SESSION_BEHIND_IT = """
            SELECT 1 FROM workout_sessions s2
                     WHERE s2.user_id = a.user_id
                       AND a.source = 'IN_APP'
                       AND s2.id::text = a.external_id
            """;

    /**
     * Both kinds of workout, newest first.
     *
     * <p>Gym sets are counted in a correlated subquery per session. That is one small index scan a
     * row over a page of twenty, which is cheaper than joining and grouping the whole union — and
     * it keeps the two branches independent, so neither has to carry the other's columns.
     */
    private static final String PAGE = """
            SELECT kind, id, started_at, label, sport, distance_km, duration_min, pace_s_km,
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
                       -- Una seduta di palestra non ha un passo, e la colonna deve esserci lo
                       -- stesso: le due meta' di una UNION hanno le stesse colonne nello stesso
                       -- ordine, e una in meno qui sposterebbe tutte quelle dopo di uno.
                       NULL::numeric AS pace_s_km,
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
                       a.avg_pace_s_km AS pace_s_km,
                       NULL::int AS sets_done,
                       NULL::int AS sets_total,
                       false AS in_progress
                  FROM activities a
                 WHERE a.user_id = ?
                   AND NOT EXISTS (%s)
            ) history
            ORDER BY started_at DESC, id DESC
            LIMIT ? OFFSET ?
            """.formatted(HAS_A_SESSION_BEHIND_IT);

    private static final String COUNT = """
            SELECT (SELECT count(*) FROM workout_sessions WHERE user_id = ?)
                 + (SELECT count(*) FROM activities a
                     WHERE a.user_id = ? AND NOT EXISTS (%s))
            """.formatted(HAS_A_SESSION_BEHIND_IT);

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
                nullableDouble(rs, "pace_s_km"),
                nullableInt(rs, "sets_done"),
                nullableInt(rs, "sets_total"),
                rs.getBoolean("in_progress"),
                // Records are a fact about a workout's place among all the others, which this row
                // cannot know. TrainingHistoryService fills them in from one query over the account.
                null);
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
