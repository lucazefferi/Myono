package app.myono.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.model.TelemetryMetric;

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

    /**
     * The longest a single heart-rate reading may stand for. Beyond this the gap is a pause - the
     * watch stopped, the strap came off - not time spent at that heart rate.
     */
    static final int MOST_SECONDS_PER_READING = 30;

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
        if (metric.derived()) {
            throw new IllegalArgumentException("A derived series is computed, not read: " + metric);
        }
        String column = metric.column();

        // Offsets are computed in SQL so the JVM never handles a timestamp per row.
        String sql = app.myono.util.TextTemplate.fill("""
                SELECT EXTRACT(EPOCH FROM (time - MIN(time) OVER ()))::int AS offset_s, %s AS value
                FROM telemetry_samples
                WHERE activity_id = ? AND user_id = ?
                ORDER BY time
                """, column);

        List<Sample> samples = new ArrayList<>();
        jdbc.query(sql, rs -> {
            int offset = rs.getInt("offset_s");
            double value = rs.getDouble("value");
            // wasNull() speaks of the last column read, so the value is read last. It used to be
            // read first, wasNull() spoke of the offset, and every gap - a stop at a traffic light, a
            // treadmill's altitude - came back as a zero on the chart (scan S-132).
            samples.add(new Sample(offset, rs.wasNull() ? null : value));
        }, activityId, userId);
        return samples;
    }

    /**
     * Quali di questi allenamenti aspettano ancora una serie misurata (05/12): nessun campione, o solo quelli ricostruiti
     * da uno screenshot, che la prima serie di un dispositivo sostituisce ({@code TelemetryIntake}). Una query per il
     * lotto del telefono, non una per allenamento: l'{@code EXISTS} va per allenamento sull'indice {@code (activity_id,
     * time)}.
     */
    public java.util.Set<UUID> wantingSeries(UUID userId, java.util.Collection<UUID> activityIds) {
        if (activityIds == null || activityIds.isEmpty()) {
            return java.util.Set.of();
        }
        return new java.util.HashSet<>(jdbc.query("""
                SELECT a.id FROM activities a
                WHERE a.user_id = ? AND a.id = ANY(CAST(? AS uuid[]))
                  AND (a.series_from_photo
                       OR NOT EXISTS (SELECT 1 FROM telemetry_samples t WHERE t.activity_id = a.id AND t.user_id = a.user_id))
                """, (rs, row) -> rs.getObject(1, UUID.class), userId, SqlArrays.uuids(activityIds)));
    }

    /**
     * Whether the series of this workout was rebuilt from a screenshot's charts (V163): approximate, and the first
     * device series to arrive takes its place.
     */
    public boolean isEstimate(UUID activityId, UUID userId) {
        Boolean estimate = jdbc.query(
                "SELECT series_from_photo FROM activities WHERE id = ? AND user_id = ?",
                resultSet -> resultSet.next() ? Boolean.valueOf(resultSet.getBoolean(1)) : Boolean.FALSE, activityId, userId);
        return Boolean.TRUE.equals(estimate);
    }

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

    /**
     * Counts how long the athlete spent in each heart-rate band.
     *
     * <p>A reading stands for the time until the next one, up to {@link #MOST_SECONDS_PER_READING}.
     * It used to count one second per reading, "which is how devices record": true at 1 Hz, and
     * short for a watch in smart recording, which writes every few seconds - and since an import
     * keeps at most a few thousand readings of a long session (scan S-088), a reading can stand for
     * several seconds by design. The gap is computed in SQL, the rows stream through a callback and
     * never sit in a list.
     *
     * <p>The top band has no ceiling: an athlete can beat the maximum their profile assumes, and a
     * reading above it still counts, in the last zone.
     *
     * @param bounds ascending lower bounds of the zones, e.g. {@code [95, 114, 133, 152, 171]}
     * @return seconds per zone index (0-based), aligned with {@code bounds}
     */
    public int[] secondsPerHeartRateZone(UUID activityId, UUID userId, int[] bounds) {
        double[] seconds = new double[bounds.length];
        jdbc.query("""
                SELECT hr, CAST(LEAST(COALESCE(
                           EXTRACT(EPOCH FROM (LEAD(time) OVER (ORDER BY time) - time)), 1), ?)
                       AS double precision) AS seconds
                FROM telemetry_samples
                WHERE activity_id = ? AND user_id = ? AND hr IS NOT NULL
                """, rs -> {
            int hr = rs.getInt("hr");
            double lasted = rs.getDouble("seconds");
            for (int zone = bounds.length - 1; zone >= 0; zone--) {
                if (hr >= bounds[zone]) {
                    seconds[zone] += lasted;
                    return;
                }
            }
        }, MOST_SECONDS_PER_READING, activityId, userId);
        int[] rounded = new int[bounds.length];
        for (int zone = 0; zone < bounds.length; zone++) {
            rounded[zone] = (int) Math.round(seconds[zone]);
        }
        return rounded;
    }

    /** One reading: seconds since the activity started, and the value (null when not recorded). */
    public record Sample(int offsetSeconds, Double value) {
    }
}
