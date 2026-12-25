package app.myono.repository;



import app.myono.dto.ParsedSample;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;


/**
 * Bulk-inserts telemetry samples with plain JDBC.
 *
 * <p>Deliberately not JPA. Hibernate earns its keep on entities with a life cycle — users,
 * activities, jobs — but telemetry is write-once data that is never updated or deleted
 * individually. Running millions of such rows through a persistence context means paying for dirty
 * checking and identity management that will never be used (spec §5.2). There is no JPA entity for
 * this table at all; reads happen through projections.
 *
 * <p>Two things make this fast enough to hit the 20,000 rows/second target: batches of 1,000, and
 * {@code reWriteBatchedInserts=true} on the datasource, which lets the PostgreSQL driver collapse a
 * batch into a single multi-VALUES statement (spec §8.3).
 */
@Component
public class TelemetryBatchWriter {

    /**
     * Rows per batch. Large enough to amortise round trips, small enough that a single statement
     * stays a reasonable size.
     */
    private static final int BATCH_SIZE = 1_000;

    private static final String INSERT_SQL =
            """
            INSERT INTO telemetry_samples
                (time, activity_id, user_id, hr, pace_s_km, speed_m_s, power_w, cadence, altitude_m, distance_m,
                 vertical_oscillation_mm, vertical_ratio, ground_contact_ms)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;

    public TelemetryBatchWriter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Holds the series of one workout for the rest of the transaction: one writer at a time.
     *
     * <p>A transaction-scoped advisory lock, keyed on the workout: released by the commit or the
     * rollback, never by hand. What it serialises is {@code TelemetryIntake}'s "has it a series
     * already?" followed by the write - two sources at the same moment would otherwise both hear no.
     * Two workouts that happen to fold onto the same key only wait for each other.
     */
    public void lock(UUID activityId) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(?)", resultSet -> null,
                activityId.getMostSignificantBits() ^ activityId.getLeastSignificantBits());
    }

    /** Says whether the series now on this workout is an estimate from a screenshot. */
    public void markEstimate(UUID activityId, UUID userId, boolean estimate) {
        jdbcTemplate.update("UPDATE activities SET series_from_photo = ? WHERE id = ? AND user_id = ?",
                estimate, activityId, userId);
    }

    /**
     * Says whether the series now on this workout has the phone's readings (V295), read with the rule of the blocks (V296,
     * 17/12): a phone's series written from today is both, and is not asked again.
     */
    public void markPhoneHeart(UUID activityId, UUID userId, boolean fromThePhone) {
        jdbcTemplate.update(
                "UPDATE activities SET series_heart_from_phone = ?, series_phone_blocks = ? WHERE id = ? AND user_id = ?",
                fromThePhone, fromThePhone, activityId, userId);
    }

    /** Says whether the series now on this workout is the pace of Myono's own live recording, waiting for a device's (V288). */
    public void markLive(UUID activityId, UUID userId, boolean live) {
        jdbcTemplate.update("UPDATE activities SET series_from_live = ? WHERE id = ? AND user_id = ?",
                live, activityId, userId);
    }

    /**
     * Drops the series of one workout, to write a better one in its place: an estimate from a screenshot, or the live
     * recording's pace once a device's series is joined to it ({@code TelemetryIntake}). TimescaleDB 2.13 deletes from a compressed chunk too.
     */
    public int forget(UUID activityId, UUID userId) {
        return jdbcTemplate.update("DELETE FROM telemetry_samples WHERE activity_id = ? AND user_id = ?",
                activityId, userId);
    }

    /**
     * The workouts of an athlete that the phone and Myono, the athlete's hand or a screenshot both saw, and no file or
     * watch provider did: the ones that stay when the phone's data go, with a series that may hold the phone's readings.
     * One with a {@code .FIT} is left alone: the file's series takes the phone's place, and V295 marked some of those too.
     */
    private static final String SHARED_WITH_THE_PHONE = """
            SELECT a.id, a.series_from_photo, a.series_heart_from_phone,
                   EXISTS (SELECT 1 FROM activity_sources s
                           JOIN workout_sessions w ON w.user_id = s.user_id AND w.id::text = s.external_id
                           WHERE s.activity_id = a.id AND s.user_id = a.user_id AND s.provider = 'IN_APP'
                             AND w.client_key IS NOT NULL AND w.distance_m IS NOT NULL
                             AND NOT w.distance_typed) AS recorded_live
            FROM activities a
            WHERE a.user_id = ? AND NOT a.series_from_live
              AND EXISTS (SELECT 1 FROM activity_sources s WHERE s.activity_id = a.id AND s.user_id = a.user_id
                          AND s.provider IN ('HEALTHKIT', 'HEALTH_CONNECT'))
              AND EXISTS (SELECT 1 FROM activity_sources s WHERE s.activity_id = a.id AND s.user_id = a.user_id
                          AND s.provider IN ('IN_APP', 'MANUAL', 'PHOTO'))
              AND NOT EXISTS (SELECT 1 FROM activity_sources s WHERE s.activity_id = a.id AND s.user_id = a.user_id
                              AND s.provider NOT IN ('HEALTHKIT', 'HEALTH_CONNECT', 'IN_APP', 'MANUAL', 'PHOTO'))
            """;

    private record Shared(UUID id, boolean photo, boolean phoneHeart, boolean live) {
    }

    /**
     * Takes the phone's readings out of the series of the workouts that stay when the phone's data are erased. Asked
     * before the observations go, because they are what says which workouts the phone saw. A screenshot keeps its lines
     * without the phone's heart rate, a run recorded live keeps its pace and distance, and every other series was the
     * phone's alone and goes. The statements do not grow with the history.
     *
     * <p>A series older than thirty days is compressed (V1), and TimescaleDB refuses a transaction that opens more than a
     * hundred thousand of its rows: some thirty workouts, and the whole erasure failed. The ceiling is lifted here only.
     */
    public void forgetThePhone(UUID userId) {
        List<Shared> shared = jdbcTemplate.query(SHARED_WITH_THE_PHONE, (rs, row) -> new Shared(
                rs.getObject("id", UUID.class), rs.getBoolean("series_from_photo"),
                rs.getBoolean("series_heart_from_phone"), rs.getBoolean("recorded_live")), userId);
        if (shared.isEmpty()) {
            return;
        }
        jdbcTemplate.queryForObject(
                "SELECT set_config('timescaledb.max_tuples_decompressed_per_dml_transaction', '0', true)", String.class);
        onTheSeries("UPDATE telemetry_samples SET hr = NULL", " AND hr IS NOT NULL", userId,
                shared.stream().filter(one -> one.photo() && one.phoneHeart()));
        onTheSeries("UPDATE telemetry_samples SET hr = NULL, power_w = NULL, cadence = NULL, altitude_m = NULL,"
                + " vertical_oscillation_mm = NULL, vertical_ratio = NULL, ground_contact_ms = NULL", "", userId,
                shared.stream().filter(one -> !one.photo() && one.live()));
        onTheSeries("DELETE FROM telemetry_samples", " AND pace_s_km IS NULL AND speed_m_s IS NULL AND distance_m IS NULL",
                userId, shared.stream().filter(one -> !one.photo() && one.live()));
        onTheSeries("DELETE FROM telemetry_samples", "", userId,
                shared.stream().filter(one -> !one.photo() && !one.live()));
        jdbcTemplate.update("UPDATE activities SET series_heart_from_phone = FALSE, series_phone_blocks = FALSE"
                + " WHERE user_id = ? AND id = ANY(?)", userId, idsOf(shared.stream()));
    }

    private void onTheSeries(String change, String and, UUID userId, Stream<Shared> workouts) {
        UUID[] ids = idsOf(workouts);
        if (ids.length > 0) {
            jdbcTemplate.update(change + " WHERE user_id = ? AND activity_id = ANY(?)" + and, userId, ids);
        }
    }

    private static UUID[] idsOf(Stream<Shared> workouts) {
        return workouts.map(Shared::id).toArray(UUID[]::new);
    }

    /**
     * Writes every sample of one activity.
     *
     * <p>Runs in the caller's transaction, so telemetry and the activity row commit together: a
     * half-imported workout is never visible (spec §8.2).
     *
     * @param userId     denormalized onto each row so tenant filtering needs no join (spec §6.1)
     * @return how many rows were written
     */
    public int write(UUID activityId, UUID userId, List<ParsedSample> samples) {
        if (samples.isEmpty()) {
            return 0;
        }

        jdbcTemplate.batchUpdate(INSERT_SQL, samples, BATCH_SIZE, (ps, sample) -> {
            ps.setTimestamp(1, Timestamp.from(sample.time()));
            ps.setObject(2, activityId);
            ps.setObject(3, userId);
            setShort(ps, 4, sample.heartRate());
            setFloat(ps, 5, sample.paceSecKm());
            setFloat(ps, 6, sample.speedMs());
            setShort(ps, 7, sample.powerWatts());
            setShort(ps, 8, sample.cadence());
            setFloat(ps, 9, sample.altitudeM());
            setFloat(ps, 10, sample.distanceM());
            setFloat(ps, 11, sample.verticalOscillationMm());
            setFloat(ps, 12, sample.verticalRatio());
            setShort(ps, 13, sample.groundContactMs());
        });

        return samples.size();
    }

    /**
     * Binds a nullable integer as SMALLINT.
     *
     * <p>Missing readings are normal — a watch without a power meter reports none — so null has to
     * be bound explicitly rather than defaulted to zero, which would look like real data.
     */
    private void setShort(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.SMALLINT);
        } else {
            // Clamp rather than fail: one implausible spike from a device should not lose the
            // entire session.
            ps.setShort(index, (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value)));
        }
    }

    private void setFloat(PreparedStatement ps, int index, Float value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.REAL);
        } else {
            ps.setFloat(index, value);
        }
    }
}
