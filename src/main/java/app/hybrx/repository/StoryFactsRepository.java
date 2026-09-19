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
 * The four or five numbers a share card needs, in one statement.
 *
 * <p>The alternative was to reuse the detail services the two pages already have. It would have
 * worked and it would have been wrong: the gym one loads every exercise with every set and every
 * note in order to count the completed ones, which is a lot of rows to move across the wire so that
 * a picture can say "24". The database counts better than we do.
 *
 * <p><b>One query for both kinds of workout</b>, because the card is opened from the dashboard,
 * where even a gym session is an {@code activities} row: finishing a workout in the application
 * writes a companion row so that an hour of barbell work counts towards the weekly volume like any
 * other training. So the id is always an activity id, and this query asks the companion's session
 * for the sets when there is one. Two endpoints and two queries would have meant the caller
 * deciding which table an id belongs to, which is a decision nobody can make from a URL.
 *
 * <p><b>The query filters on the athlete, and the id alone never selects a row.</b> This is the
 * shape the whole application uses — ownership inside the query, not a check above it — and it is
 * the reason changing a UUID in the address bar reaches nothing.
 */
@Repository
public class StoryFactsRepository {

    /**
     * One workout, whichever table it started in.
     *
     * <p><b>Three things are decided here rather than later.</b>
     *
     * <p>The <b>sets</b> are counted only for a companion row, joined the way the history page
     * joins them — {@code s.id::text = a.external_id}, comparing the id cast to text and never the
     * column cast to uuid, because {@code external_id} also holds Strava ids like "en-3" and
     * casting those would fail the whole query.
     *
     * <p>The <b>heart rate</b> is dropped for a gym session. The companion row can carry one when
     * the athlete happened to be wearing a watch, and a pulse printed beside a set count says
     * nothing about the workout — a gym card is time, sets and calories. Nulling it here is what
     * makes that true everywhere, instead of in whichever caller remembers.
     *
     * <p>The <b>calories</b> are read, never recomputed: the estimate is written once when the
     * workout is finished, so the card and the history cannot disagree. A session finished before
     * that estimate existed simply has none, and the card shows two figures instead of three.
     */
    private static final String ONE = """
            SELECT (a.source = 'IN_APP') AS gym,
                   a.distance_m,
                   a.duration_s,
                   a.avg_pace_s_km,
                   CASE WHEN a.source = 'IN_APP' THEN NULL ELSE a.avg_hr END AS avg_hr,
                   a.calories,
                   (SELECT count(*) FROM workout_set_logs l
                      JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                      JOIN workout_sessions s ON s.id = n.session_id
                     WHERE a.source = 'IN_APP'
                       AND s.user_id = a.user_id
                       AND s.id::text = a.external_id
                       AND l.completed)::int AS sets_done
              FROM activities a
             WHERE a.id = ? AND a.user_id = ?
            """;

    private final JdbcTemplate jdbc;

    public StoryFactsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<StoryFacts> find(UUID activityId, UUID userId) {
        List<StoryFacts> rows = jdbc.query(ONE, (rs, row) -> new StoryFacts(
                rs.getBoolean("gym"),
                nullableDouble(rs, "distance_m"),
                nullableInt(rs, "duration_s"),
                nullableDouble(rs, "avg_pace_s_km"),
                nullableInt(rs, "avg_hr"),
                nullableInt(rs, "calories"),
                nullableInt(rs, "sets_done")),
                activityId, userId);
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
