package app.koraei.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.model.TelemetryMetric;

/**
 * Reads telemetry samples back out of the hypertable.
 *
 * <p>There is no JPA entity for {@code telemetry_samples} (spec §5.2), so reads happen here as
 * plain projections. Queries always filter by {@code activity_id}, which the {@code (activity_id,
 * time)} index covers, and by {@code user_id} as well: the ownership check has already run in the
 * service, and this is the second layer that makes a mistake there harmless.
 */
@Repository
public class TelemetryQueryRepository {

    private final JdbcTemplate jdbc;

    public TelemetryQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Reads one metric for one activity, in chronological order.
     *
     * <p>The column name comes from {@link TelemetryMetric}, so the interpolation below can only
     * ever produce one of seven known column names.
     *
     * @return every recorded sample, gaps included as null values, ready to be thinned for display
     */
    public List<Sample> readSeries(UUID activityId, UUID userId, TelemetryMetric metric) {
        String column = metric.column();

        // Offsets are computed in SQL so the JVM never handles a timestamp per row.
        String sql = """
                SELECT EXTRACT(EPOCH FROM (time - MIN(time) OVER ()))::int AS offset_s, %s AS value
                FROM telemetry_samples
                WHERE activity_id = ? AND user_id = ?
                ORDER BY time
                """.formatted(column);

        List<Sample> samples = new ArrayList<>();
        jdbc.query(sql, rs -> {
            double value = rs.getDouble("value");
            samples.add(new Sample(rs.getInt("offset_s"), rs.wasNull() ? null : value));
        }, activityId, userId);
        return samples;
    }

    /**
     * Counts how long the athlete spent in each heart-rate band.
     *
     * <p>Done as one grouped query rather than by streaming samples into Java: the database is
     * already holding the rows, and returning five numbers instead of thousands keeps the detail
     * page fast.
     *
     * @param bounds ascending lower bounds of the zones, e.g. {@code [95, 114, 133, 152, 171]}
     * @return seconds per zone index (0-based), aligned with {@code bounds}
     */
    /**
     * Whether any samples are still stored for this activity.
     *
     * <p>Needed because they will not be, eventually: samples older than thirteen months are
     * dropped (migration V5). The page has to say so rather than draw an empty chart card, and it
     * has to say it from the server — the browser finding an empty series cannot distinguish
     * "never had detailed data" from "no longer kept".
     *
     * <p>{@code EXISTS} rather than a count: the answer is a boolean and the query can stop at the
     * first row. The user id is in the predicate for the same reason it is everywhere else — an
     * activity id alone must never be enough to learn anything (spec §7.6).
     */
    public boolean hasSamples(UUID activityId, UUID userId) {
        Boolean present = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM telemetry_samples WHERE activity_id = ? AND user_id = ?)",
                Boolean.class, activityId, userId);
        return Boolean.TRUE.equals(present);
    }

    public int[] secondsPerHeartRateZone(UUID activityId, UUID userId, int[] bounds) {
        int[] seconds = new int[bounds.length];
        // One row per sample is one second of recording at 1 Hz, which is how devices record.
        jdbc.query("""
                SELECT hr FROM telemetry_samples
                WHERE activity_id = ? AND user_id = ? AND hr IS NOT NULL
                """, rs -> {
            int hr = rs.getInt("hr");
            for (int zone = bounds.length - 1; zone >= 0; zone--) {
                if (hr >= bounds[zone]) {
                    seconds[zone]++;
                    return;
                }
            }
        }, activityId, userId);
        return seconds;
    }

    /** One reading: seconds since the activity started, and the value (null when not recorded). */
    public record Sample(int offsetSeconds, Double value) {
    }
}
