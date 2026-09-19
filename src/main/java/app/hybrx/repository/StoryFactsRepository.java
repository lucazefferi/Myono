package app.hybrx.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.hybrx.dto.StoryFacts;

/**
 * The four or five numbers a share card needs, read in one statement per kind.
 *
 * <p>The alternative was to reuse the detail services the two pages already have. It would have
 * worked and it would have been wrong: the gym one loads every exercise with every set and every
 * note in order to count the completed ones, which is a lot of rows to move across the wire so
 * that a picture can say "24". The database counts better than we do.
 *
 * <p><b>Both queries filter on the athlete, and the id alone never selects a row.</b> This is the
 * shape the whole application uses — ownership inside the query, not a check above it — and it is
 * the reason changing a UUID in the address bar reaches nothing.
 */
@Repository
public class StoryFactsRepository {

    /**
     * A finished gym session.
     *
     * <p>The calories come from the companion activity row that finishing a workout writes, which
     * is where the estimate lives; nothing recomputes it here, so the card and the history cannot
     * disagree. A session finished before that companion existed simply has none, and the card
     * shows two figures instead of three.
     *
     * <p><b>No heart rate, and it is left out here rather than dropped later.</b> The companion row
     * can carry one when the athlete happened to be wearing a watch, and a pulse printed beside a
     * set count says nothing about the workout — a gym card is time, sets and calories. Not
     * selecting it is what makes that true everywhere, instead of in whichever caller remembers.
     */
    private static final String GYM = """
            SELECT CASE WHEN s.finished_at IS NULL THEN NULL
                        ELSE EXTRACT(EPOCH FROM (s.finished_at - s.started_at))::int
                   END AS duration_s,
                   (SELECT count(*) FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                     WHERE n.session_id = s.id AND l.completed)::int AS sets_done,
                   (SELECT a.calories FROM activities a
                     WHERE a.user_id = s.user_id
                       AND a.source = 'IN_APP'
                       AND a.external_id = s.id::text) AS calories
              FROM workout_sessions s
             WHERE s.id = ? AND s.user_id = ?
            """;

    /** Anything that arrived from a watch, a connected account or an uploaded file. */
    private static final String ACTIVITY = """
            SELECT a.distance_m, a.duration_s, a.avg_pace_s_km, a.avg_hr, a.calories
              FROM activities a
             WHERE a.id = ? AND a.user_id = ?
            """;

    private final JdbcTemplate jdbc;

    public StoryFactsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<StoryFacts> gymSession(UUID sessionId, UUID userId) {
        return one(jdbc.query(GYM, (rs, row) -> new StoryFacts(
                true,
                null,
                nullableInt(rs, "duration_s"),
                null,
                null,
                nullableInt(rs, "calories"),
                nullableInt(rs, "sets_done")),
                sessionId, userId));
    }

    public Optional<StoryFacts> activity(UUID activityId, UUID userId) {
        return one(jdbc.query(ACTIVITY, (rs, row) -> new StoryFacts(
                false,
                nullableDouble(rs, "distance_m"),
                nullableInt(rs, "duration_s"),
                nullableDouble(rs, "avg_pace_s_km"),
                nullableInt(rs, "avg_hr"),
                nullableInt(rs, "calories"),
                null),
                activityId, userId));
    }

    private static Optional<StoryFacts> one(List<StoryFacts> rows) {
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    // getDouble/getInt return 0 for SQL NULL, so wasNull() is what tells a missing heart rate from
    // a recorded zero. Same two helpers as TrainingHistoryRepository, for the same reason.
    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
