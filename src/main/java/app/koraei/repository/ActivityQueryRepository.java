package app.koraei.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.dto.ActivityFilter;
import app.koraei.dto.ActivitySummary;
import app.koraei.model.Activity;

/**
 * Read queries for activity lists and dashboard figures.
 *
 * <p>Separate from {@link ActivityRepository} (Spring Data, used for writes and single lookups)
 * because these are reporting queries: they select a handful of columns, aggregate, and never need
 * an entity. Running them through JPA would build objects only to discard them.
 *
 * <p><b>Every method takes a user id and every SQL statement filters on it.</b> That is not a
 * convention here, it is the thing standing between one athlete and another's medical data (spec
 * §7.6). Values are always bound as parameters — no SQL is ever assembled from user input.
 */
@Repository
public class ActivityQueryRepository {

    private final JdbcTemplate jdbc;

    public ActivityQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * One page of the athlete's activities, newest first.
     *
     * <p>Matches the {@code (user_id, start_time DESC)} index exactly, so PostgreSQL uses it for
     * both the filtering and the ordering and never sorts a result set in memory.
     *
     * @param limit  page size, already validated by the caller
     * @param offset rows to skip
     */
    public List<ActivitySummary> findPage(UUID userId, ActivityFilter filter, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, start_time, sport_type, title, duration_s, distance_m,
                       avg_pace_s_km, avg_hr, max_hr, training_load, calories, source, external_id
                FROM activities
                WHERE user_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(userId);
        appendFilters(sql, params, filter);

        sql.append(" ORDER BY start_time DESC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);

        return jdbc.query(sql.toString(), this::mapSummary, params.toArray());
    }

    /** Total matching rows, for the pager. */
    public long count(UUID userId, ActivityFilter filter) {
        StringBuilder sql = new StringBuilder("SELECT count(*) FROM activities WHERE user_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(userId);
        appendFilters(sql, params, filter);

        Long total = jdbc.queryForObject(sql.toString(), Long.class, params.toArray());
        return total != null ? total : 0L;
    }

    /** Distinct sports the athlete has recorded, to populate the filter dropdown. */
    public List<String> distinctSports(UUID userId) {
        return jdbc.queryForList(
                "SELECT DISTINCT sport_type FROM activities WHERE user_id = ? ORDER BY sport_type",
                String.class, userId);
    }

    /**
     * Sum of training load over a recent window, used for the acute:chronic ratio (RF-09).
     *
     * @param days how far back to look from now
     * @return the total, or 0 when there is nothing recorded
     */
    public double trainingLoadOverLastDays(UUID userId, int days) {
        Double total = jdbc.queryForObject("""
                SELECT COALESCE(sum(training_load), 0)
                FROM activities
                WHERE user_id = ? AND start_time >= now() - make_interval(days => ?)
                """, Double.class, userId, days);
        return total != null ? total : 0.0;
    }

    /**
     * What the athlete's training has cost since a given instant, in kilocalories.
     *
     * <p>For the expenditure tile, which is asked for "today" — and today begins at the athlete's
     * own midnight, so the caller passes the instant rather than this method assuming one.
     *
     * <p>A query rather than a sum over the recent-activities list, which is what the dashboard used
     * to do. That list is capped at a handful of rows for the card that draws it, so a fourth
     * workout in a day was silently not counted, and after a few days of not training the figure
     * sometimes came from activities that were no longer today's at all. Both faults look identical
     * from the outside: a number that will not move.
     *
     * @return the total, or 0 when nothing recorded a calorie figure
     */
    public int caloriesSince(UUID userId, Instant since) {
        Integer total = jdbc.queryForObject("""
                SELECT COALESCE(sum(calories), 0)
                FROM activities
                WHERE user_id = ? AND start_time >= ?
                """, Integer.class, userId, java.sql.Timestamp.from(since));
        return total != null ? total : 0;
    }

    /**
     * Whether any workout since that instant carried a measured calorie figure.
     *
     * <p>The difference between "you burned 2400 kcal today" and "we estimated 2400 kcal today",
     * which the athlete is entitled to know before eating against it.
     */
    public boolean hasMeasuredCaloriesSince(UUID userId, Instant since) {
        Boolean any = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM activities
                    WHERE user_id = ? AND start_time >= ? AND calories IS NOT NULL
                          AND source <> ?
                )
                """, Boolean.class, userId, java.sql.Timestamp.from(since), Activity.SOURCE_IN_APP);
        return Boolean.TRUE.equals(any);
    }

    /**
     * Weekly distance totals for the bar chart on the dashboard.
     *
     * <p>Grouped in the database rather than in Java: returning 8 rows instead of every activity
     * of the last two months keeps this cheap no matter how much the athlete trains.
     *
     * @return one row per week, oldest first; weeks with no training are absent
     */
    public List<WeeklyVolume> weeklyVolumes(UUID userId, int weeks) {
        return jdbc.query("""
                SELECT date_trunc('week', start_time) AS week_start,
                       COALESCE(sum(distance_m), 0)   AS meters,
                       COALESCE(sum(duration_s), 0)   AS seconds,
                       count(*)                       AS sessions
                FROM activities
                WHERE user_id = ? AND start_time >= date_trunc('week', now()) - make_interval(weeks => ?)
                GROUP BY week_start
                ORDER BY week_start
                """,
                (rs, row) -> new WeeklyVolume(
                        rs.getTimestamp("week_start").toInstant(),
                        rs.getDouble("meters"),
                        rs.getInt("seconds"),
                        rs.getInt("sessions")),
                userId, weeks);
    }

    /** A single week's totals. */
    public record WeeklyVolume(Instant weekStart, double distanceMeters, int durationSeconds, int sessions) {
    }

    /** Appends optional filters as bound parameters. */
    private void appendFilters(StringBuilder sql, List<Object> params, ActivityFilter filter) {
        if (filter == null) {
            return;
        }
        if (filter.sportType() != null && !filter.sportType().isBlank()) {
            sql.append(" AND sport_type = ?");
            params.add(filter.sportType());
        }
        if (filter.from() != null) {
            sql.append(" AND start_time >= ?");
            params.add(java.sql.Timestamp.from(filter.from().atStartOfDay(ZoneOffset.UTC).toInstant()));
        }
        if (filter.to() != null) {
            // Inclusive of the whole end day, which is what a person means by "up to the 14th".
            sql.append(" AND start_time < ?");
            params.add(java.sql.Timestamp.from(
                    filter.to().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
        }
    }

    private ActivitySummary mapSummary(ResultSet rs, int rowNum) throws SQLException {
        String source = rs.getString("source");
        return new ActivitySummary(
                rs.getObject("id", UUID.class),
                rs.getTimestamp("start_time").toInstant(),
                rs.getString("sport_type"),
                rs.getString("title"),
                nullableInt(rs, "duration_s"),
                nullableDouble(rs, "distance_m"),
                nullableDouble(rs, "avg_pace_s_km"),
                nullableInt(rs, "avg_hr"),
                nullableInt(rs, "max_hr"),
                nullableDouble(rs, "training_load"),
                nullableInt(rs, "calories"),
                source,
                inAppSessionId(source, rs.getString("external_id")));
    }

    /**
     * The workout session behind an in-app row.
     *
     * <p>Only for {@code IN_APP}, and parsed rather than trusted: {@code external_id} holds a
     * Strava id for one source and a file hash for another, so reading it as a session id anywhere
     * else would be wrong. A value that is not a UUID yields null rather than an exception — a
     * malformed row must not be able to take the whole history page down.
     */
    private static UUID inAppSessionId(String source, String externalId) {
        if (!Activity.SOURCE_IN_APP.equals(source) || externalId == null) {
            return null;
        }
        try {
            return UUID.fromString(externalId);
        } catch (IllegalArgumentException notAUuid) {
            return null;
        }
    }

    /** {@code getInt} turns SQL NULL into 0, which would look like a real measurement. */
    private Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }
}
