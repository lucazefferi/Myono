package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.HeartPreview;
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
     * The heart rate of several workouts for their small line, in one read: each workout's time, from its first reading to its
     * last, in {@link HeartPreview#POINTS} equal slices, and per slice the readings, their mean second and their mean rate. A
     * slice without readings is not there. Averaged here since 25/12: a page of the feed carried tens of thousands of readings
     * to draw thirty points each.
     */
    public java.util.Map<UUID, List<HeartPreview.Slice>> heartSlicesOf(UUID userId, java.util.Collection<UUID> activityIds) {
        java.util.Map<UUID, List<HeartPreview.Slice>> out = new java.util.HashMap<>();
        if (activityIds == null || activityIds.isEmpty()) {
            return out;
        }
        int points = HeartPreview.POINTS;
        jdbc.query("""
                WITH readings AS (
                    SELECT activity_id, hr, EXTRACT(EPOCH FROM (time - MIN(time) OVER workout))::int AS second,
                           EXTRACT(EPOCH FROM (MAX(time) OVER workout - MIN(time) OVER workout))::int AS span
                    FROM telemetry_samples
                    WHERE user_id = ? AND activity_id = ANY(CAST(? AS uuid[])) AND hr IS NOT NULL
                    WINDOW workout AS (PARTITION BY activity_id)),
                sliced AS (
                    SELECT activity_id, hr, second,
                           CASE WHEN span = 0 THEN 0 ELSE LEAST(? - 1, FLOOR(second::float8 / span * ?))::int END AS slice
                    FROM readings)
                SELECT activity_id, COUNT(*) AS readings, AVG(second)::float8 AS seconds, AVG(hr)::float8 AS bpm
                FROM sliced
                GROUP BY activity_id, slice
                ORDER BY activity_id, slice
                """, rs -> {
            out.computeIfAbsent(rs.getObject("activity_id", UUID.class), id -> new ArrayList<>()).add(
                    new HeartPreview.Slice(rs.getInt("readings"), rs.getDouble("seconds"), rs.getDouble("bpm")));
        }, userId, SqlArrays.uuids(activityIds), points, points);
        return out;
    }

    /** The average and the highest heart rate of a workout's series. */
    public record Heart(int average, int highest) {
    }

    /** The heart rate of this workout's series, if it has one; the athlete's own rows only. */
    public java.util.Optional<Heart> heartOf(UUID activityId, UUID userId) {
        return jdbc.query("""
                SELECT ROUND(AVG(hr))::int AS average, MAX(hr)::int AS highest
                FROM telemetry_samples
                WHERE activity_id = ? AND user_id = ? AND hr IS NOT NULL
                """, rs -> {
            if (!rs.next() || rs.getObject("average") == null) {
                return java.util.Optional.<Heart>empty();
            }
            return java.util.Optional.of(new Heart(rs.getInt("average"), rs.getInt("highest")));
        }, activityId, userId);
    }

    /**
     * Quali di questi allenamenti aspettano ancora una serie misurata (05/12): nessun campione, o solo quelli ricostruiti
     * da uno screenshot, che la prima serie di un dispositivo sostituisce, o solo il passo della corsa registrata in Myono,
     * a cui si unisce (13/12, {@code TelemetryIntake}); o del telefono, con il battito nella serie e non nel riepilogo
     * (21/12: rimandata, ne prende la media, {@code HealthSeriesService.heartFromTheSeries}). Una query per il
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
                  AND ((a.series_from_photo AND NOT a.series_heart_from_phone) OR a.series_from_live
                       OR (a.series_heart_from_phone AND NOT a.series_phone_blocks AND NOT a.series_from_photo)
                       OR (a.series_heart_from_phone AND a.avg_hr IS NULL AND EXISTS (SELECT 1 FROM telemetry_samples h
                               WHERE h.activity_id = a.id AND h.user_id = a.user_id AND h.hr IS NOT NULL))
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

    /** Whether the phone's series of this workout was read with the rule of the blocks (V296, 17/12). */
    public boolean isPhoneInBlocks(UUID activityId, UUID userId) {
        Boolean blocks = jdbc.query(
                "SELECT series_phone_blocks FROM activities WHERE id = ? AND user_id = ?",
                resultSet -> resultSet.next() ? Boolean.valueOf(resultSet.getBoolean(1)) : Boolean.FALSE, activityId, userId);
        return Boolean.TRUE.equals(blocks);
    }

    /** Whether the heart rate of this workout's series is the phone's, read from Apple Health or Health Connect (V295). */
    public boolean isPhoneHeart(UUID activityId, UUID userId) {
        Boolean phone = jdbc.query(
                "SELECT series_heart_from_phone FROM activities WHERE id = ? AND user_id = ?",
                resultSet -> resultSet.next() ? Boolean.valueOf(resultSet.getBoolean(1)) : Boolean.FALSE, activityId, userId);
        return Boolean.TRUE.equals(phone);
    }

    /**
     * Whether the series of this workout is the pace and distance of Myono's own live recording (V288): a device's series
     * that arrives later is joined to it second by second.
     */
    public boolean isLive(UUID activityId, UUID userId) {
        Boolean live = jdbc.query(
                "SELECT series_from_live FROM activities WHERE id = ? AND user_id = ?",
                resultSet -> resultSet.next() ? Boolean.valueOf(resultSet.getBoolean(1)) : Boolean.FALSE, activityId, userId);
        return Boolean.TRUE.equals(live);
    }

    /**
     * Whether the series of this workout is the phone's and nothing else (21/12): no screenshot's lines, no live recording, and
     * a {@code .FIT} clears the phone's flag when it takes the place. One query for the rule the intake and the charts share.
     */
    public boolean isPhoneAlone(UUID activityId, UUID userId) {
        Boolean alone = jdbc.query(
                "SELECT series_heart_from_phone AND NOT series_from_photo AND NOT series_from_live FROM activities"
                        + " WHERE id = ? AND user_id = ?",
                resultSet -> resultSet.next() ? Boolean.valueOf(resultSet.getBoolean(1)) : Boolean.FALSE, activityId, userId);
        return Boolean.TRUE.equals(alone);
    }

    /** Every stored reading of one workout, in time order: what a join with a second series starts from. */
    public List<app.myono.dto.ParsedSample> samplesOf(UUID activityId, UUID userId) {
        return jdbc.query("""
                SELECT time, hr, speed_m_s, pace_s_km, power_w, cadence, altitude_m, distance_m,
                       vertical_oscillation_mm, vertical_ratio, ground_contact_ms
                FROM telemetry_samples
                WHERE activity_id = ? AND user_id = ?
                ORDER BY time
                """, (rs, row) -> new app.myono.dto.ParsedSample(rs.getTimestamp("time").toInstant(),
                        integer(rs, "hr"), real(rs, "speed_m_s"), real(rs, "pace_s_km"), integer(rs, "power_w"),
                        integer(rs, "cadence"), real(rs, "altitude_m"), real(rs, "distance_m"),
                        real(rs, "vertical_oscillation_mm"), real(rs, "vertical_ratio"),
                        integer(rs, "ground_contact_ms")),
                activityId, userId);
    }

    private static Integer integer(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static Float real(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        float value = rs.getFloat(column);
        return rs.wasNull() ? null : value;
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

    /**
     * The time spent at one heart rate by the workouts which share a maximum.
     *
     * @param maxUsed the maximum their zones are cut from: the profile's, or their own peak when higher
     * @param workouts how many workouts the whole read covers, the same on every row
     */
    public record HeartSeconds(int maxUsed, int hr, double seconds, int workouts) {
    }

    /**
     * The time at every heart rate of the workouts started in a stretch of time, {@code to} excluded, counted as
     * {@link #secondsPerHeartRateZone} counts one of them (27/12). A few thousand rows for a year instead of a million
     * readings, but the database walks them all: seconds of work, so never on the Home and always behind a cache.
     * The gym is left out (28/12): between two sets the heart is slow however heavy they are, and it would pass for a walk.
     *
     * <p>The bounds on {@code t.time} only spare the chunks of the other years; the start of the workout decides.
     */
    public List<HeartSeconds> heartSecondsBetween(UUID userId, int profileMaxHr, Instant from, Instant to) {
        return jdbc.query("""
                WITH readings AS (
                    SELECT t.activity_id,
                           GREATEST(CAST(? AS integer), COALESCE(a.max_hr, 0)) AS max_used,
                           t.hr,
                           LEAST(COALESCE(EXTRACT(EPOCH FROM
                               (LEAD(t.time) OVER (PARTITION BY t.activity_id ORDER BY t.time) - t.time)), 1), ?)
                               AS seconds
                      FROM activities a
                      JOIN telemetry_samples t ON t.activity_id = a.id AND t.user_id = a.user_id
                     WHERE a.user_id = ? AND a.sport_type <> 'STRENGTH' AND a.start_time >= ? AND a.start_time < ?
                       AND t.time >= ? AND t.time < ?
                       AND t.hr IS NOT NULL
                ), per_workout AS (
                    SELECT activity_id, max_used, hr, SUM(seconds) AS seconds
                      FROM readings
                     GROUP BY activity_id, max_used, hr
                )
                SELECT max_used, hr, CAST(SUM(seconds) AS double precision) AS seconds,
                       (SELECT count(DISTINCT activity_id) FROM per_workout) AS workouts
                  FROM per_workout
                 GROUP BY max_used, hr
                 ORDER BY max_used, hr
                """,
                (rs, row) -> new HeartSeconds(rs.getInt("max_used"), rs.getInt("hr"), rs.getDouble("seconds"),
                        rs.getInt("workouts")),
                profileMaxHr, MOST_SECONDS_PER_READING, userId, Timestamp.from(from), Timestamp.from(to),
                Timestamp.from(from.minus(1, ChronoUnit.DAYS)), Timestamp.from(to.plus(2, ChronoUnit.DAYS)));
    }

    /** One reading: seconds since the activity started, and the value (null when not recorded). */
    public record Sample(int offsetSeconds, Double value) {
    }
}
