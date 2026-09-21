package app.hybrx.repository;

import app.hybrx.dto.NewActivity;
import app.hybrx.model.Activity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Normalized provider observations behind the read-optimized {@code activities} projection.
 *
 * <p>The provider payload never lands here. Only the bounded fields the application already uses
 * are stored, which keeps a future provider from silently expanding the health-data footprint.
 * Every query carries the tenant key even where the activity id is globally unique: this table is
 * health data and ownership must be visible in the statement, not inferred from a foreign key.
 */
@Repository
public class ActivitySourceRepository {

    private static final String SELECT_COLUMNS = """
            activity_id, provider, external_id, original_app_id, provider_modified_at,
            start_time, sport_type, title, duration_s, moving_time_s, distance_m,
            avg_hr, max_hr, avg_pace_s_km, avg_power_w, max_power_w, avg_cadence,
            elevation_gain_m, calories, training_load, stored_file_path, data_quality, observed_at
            """;

    private final JdbcTemplate jdbc;

    public ActivitySourceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Serializes mutations for one tenant/provider for the lifetime of the surrounding transaction.
     * PostgreSQL advisory locks work across replicas without adding a permanently growing lock table.
     */
    public void lockProvider(UUID userId, String provider) {
        String key = "activity-source:" + userId + ":" + provider(provider);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
            if (rs.next()) { /* Acquiring the lock is the result. */ }
            return null;
        }, key);
    }

    /** Returns the canonical activity already owning an external provider record. */
    public Optional<UUID> findActivityId(UUID userId, String provider, String externalId) {
        if (externalId == null || externalId.isBlank()) {
            return Optional.empty();
        }
        List<UUID> ids = jdbc.query("""
                SELECT activity_id FROM activity_sources
                WHERE user_id = ? AND provider = ? AND external_id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class),
                userId, provider(provider), externalId);
        return ids.stream().findFirst();
    }

    /** One bounded query replaces an idempotency lookup for every workout in an upload batch. */
    public Set<String> findExistingExternalIds(UUID userId, String provider,
            Collection<String> externalIds) {
        if (externalIds == null || externalIds.isEmpty()) return Set.of();
        if (externalIds.size() > 100) throw new IllegalArgumentException("Too many provider ids");
        String placeholders = String.join(",", Collections.nCopies(externalIds.size(), "?"));
        var parameters = new ArrayList<Object>(externalIds.size() + 2);
        parameters.add(userId);
        parameters.add(provider(provider));
        parameters.addAll(externalIds);
        return new HashSet<>(jdbc.query("""
                SELECT external_id FROM activity_sources
                WHERE user_id = ? AND provider = ? AND external_id IN (
                """ + placeholders + ")", (rs, row) -> rs.getString(1), parameters.toArray()));
    }

    /**
     * How many observations this athlete already keeps from one provider.
     *
     * <p>Read before an import is accepted, because the limits above bound a <em>request</em> and
     * not a history: six requests a minute of a hundred summaries each is thirty-six thousand rows
     * an hour, and every one of them is a workout on somebody's history page and a row the
     * dashboard queries read. The phone cannot produce that - a thirty-day window holds what it
     * holds - so the ceiling only ever refuses a client that is not the app.
     */
    public long countFrom(UUID userId, String provider) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM activity_sources WHERE user_id = ? AND provider = ?
                """, Long.class, userId, provider(provider));
        return count == null ? 0 : count;
    }

    /** Whether this canonical workout already contains an observation from the provider. */
    public boolean existsProvider(UUID userId, UUID activityId, String provider) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM activity_sources
                    WHERE user_id = ? AND activity_id = ? AND provider = ?
                )
                """, Boolean.class, userId, activityId, provider(provider));
        return Boolean.TRUE.equals(exists);
    }

    /**
     * Stores or refreshes one observation without ever moving its external id to another workout.
     *
     * <p>The partial unique index is the race-proof idempotency guarantee. The WHERE clause on the
     * update is equally important: two concurrent imports may choose different candidate workouts,
     * and one provider id must never be reassigned by whichever transaction commits last.
     */
    public void record(UUID userId, UUID activityId, NewActivity source) {
        record(userId, activityId, source, null, null, null);
    }

    public void record(UUID userId, UUID activityId, NewActivity source, String title,
            String originalAppId, Instant providerModifiedAt) {
        String provider = provider(source.source());
        int changed = jdbc.update("""
                INSERT INTO activity_sources (
                    id, user_id, activity_id, provider, external_id, original_app_id,
                    provider_modified_at, start_time, sport_type, title, duration_s,
                    moving_time_s, distance_m, avg_hr, max_hr, avg_pace_s_km,
                    avg_power_w, max_power_w, avg_cadence, elevation_gain_m, calories,
                    training_load, stored_file_path, data_quality, observed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (user_id, provider, external_id) WHERE external_id IS NOT NULL
                DO UPDATE SET
                    original_app_id = EXCLUDED.original_app_id,
                    provider_modified_at = EXCLUDED.provider_modified_at,
                    start_time = EXCLUDED.start_time,
                    sport_type = EXCLUDED.sport_type,
                    title = COALESCE(EXCLUDED.title, activity_sources.title),
                    duration_s = EXCLUDED.duration_s,
                    moving_time_s = EXCLUDED.moving_time_s,
                    distance_m = EXCLUDED.distance_m,
                    avg_hr = EXCLUDED.avg_hr,
                    max_hr = EXCLUDED.max_hr,
                    avg_pace_s_km = EXCLUDED.avg_pace_s_km,
                    avg_power_w = EXCLUDED.avg_power_w,
                    max_power_w = EXCLUDED.max_power_w,
                    avg_cadence = EXCLUDED.avg_cadence,
                    elevation_gain_m = EXCLUDED.elevation_gain_m,
                    calories = EXCLUDED.calories,
                    training_load = EXCLUDED.training_load,
                    stored_file_path = EXCLUDED.stored_file_path,
                    data_quality = EXCLUDED.data_quality,
                    observed_at = now()
                WHERE activity_sources.activity_id = EXCLUDED.activity_id
                """,
                UUID.randomUUID(), userId, activityId, provider, blankToNull(source.externalId()),
                bounded(originalAppId, 200), timestamp(providerModifiedAt), timestamp(source.startTime()),
                source.sportType(),
                bounded(title, 120), source.durationSeconds(), source.movingTimeSeconds(),
                source.distanceMeters(), source.avgHeartRate(), source.maxHeartRate(),
                source.avgPaceSecondsPerKm(), source.avgPowerWatts(), source.maxPowerWatts(),
                source.avgCadence(), source.elevationGainMeters(), source.calories(),
                source.trainingLoad(), source.storedFilePath(), quality(provider));
        if (changed != 1) {
            throw new DataIntegrityViolationException(
                    "Provider record is already attached to another activity");
        }
    }

    /** Creates the primary observation for a legacy/direct writer before it receives another one. */
    public void ensurePrimary(Activity activity) {
        if (hasAnySource(activity.getUserId(), activity.getId())) {
            return;
        }
        NewActivity source = new NewActivity(
                activity.getStartTime(), activity.getSportType(), activity.getDurationSeconds(),
                activity.getMovingTimeSeconds(), number(activity.getDistanceMeters()),
                integer(activity.getAvgHr()), integer(activity.getMaxHr()),
                number(activity.getAvgPaceSecondsPerKm()), integer(activity.getAvgPowerWatts()),
                integer(activity.getMaxPowerWatts()), integer(activity.getAvgCadence()),
                number(activity.getElevationGainMeters()), activity.getCalories(),
                number(activity.getTrainingLoad()), activity.getExternalId(), activity.getSource(),
                activity.getFitFilePath());
        try {
            record(activity.getUserId(), activity.getId(), source, activity.getTitle(), null, null);
        } catch (DataIntegrityViolationException concurrentInsert) {
            // V87 makes the invariant atomic. Another transaction may have inserted the primary
            // after our read; accept that winner, but never hide an unrelated integrity failure.
            if (!hasAnySource(activity.getUserId(), activity.getId())) {
                throw concurrentInsert;
            }
        }
    }

    private boolean hasAnySource(UUID userId, UUID activityId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM activity_sources WHERE user_id = ? AND activity_id = ?
                )
                """, Boolean.class, userId, activityId);
        return Boolean.TRUE.equals(exists);
    }

    /** All observations for one canonical activity, best quality then oldest stable tie first. */
    public List<StoredSource> findForActivity(UUID userId, UUID activityId) {
        return jdbc.query("SELECT " + SELECT_COLUMNS + " FROM activity_sources "
                        + "WHERE user_id = ? AND activity_id = ? "
                        + "ORDER BY data_quality DESC, observed_at, provider, external_id NULLS LAST",
                this::map, userId, activityId);
    }

    /** Removes one observation and returns the canonical activity it belonged to. */
    public Optional<UUID> deleteOne(UUID userId, String provider, String externalId) {
        Optional<UUID> activityId = findActivityId(userId, provider, externalId);
        activityId.ifPresent(id -> jdbc.update("""
                DELETE FROM activity_sources
                WHERE user_id = ? AND provider = ? AND external_id = ? AND activity_id = ?
                """, userId, provider(provider), externalId, id));
        return activityId;
    }

    /** Moves one provider observation without changing any metric it originally supplied. */
    public boolean updateStartTime(UUID userId, String provider, String externalId, Instant startTime) {
        if (externalId == null || externalId.isBlank() || startTime == null) {
            return false;
        }
        return jdbc.update("""
                UPDATE activity_sources SET start_time = ?, observed_at = now()
                WHERE user_id = ? AND provider = ? AND external_id = ?
                """, timestamp(startTime), userId, provider(provider), externalId) == 1;
    }

    /** Removes every observation from one provider and returns affected canonical activities. */
    public List<UUID> deleteProvider(UUID userId, String provider) {
        String normalized = provider(provider);
        return jdbc.query("""
                DELETE FROM activity_sources
                WHERE user_id = ? AND provider = ?
                RETURNING activity_id
                """, (rs, row) -> rs.getObject(1, UUID.class), userId, normalized)
                .stream().distinct().toList();
    }

    private StoredSource map(ResultSet rs, int row) throws SQLException {
        NewActivity activity = new NewActivity(
                rs.getTimestamp("start_time").toInstant(), rs.getString("sport_type"),
                nullableInt(rs, "duration_s"), nullableInt(rs, "moving_time_s"),
                nullableDouble(rs, "distance_m"), nullableInt(rs, "avg_hr"),
                nullableInt(rs, "max_hr"), nullableDouble(rs, "avg_pace_s_km"),
                nullableInt(rs, "avg_power_w"), nullableInt(rs, "max_power_w"),
                nullableInt(rs, "avg_cadence"), nullableDouble(rs, "elevation_gain_m"),
                nullableInt(rs, "calories"), nullableDouble(rs, "training_load"),
                rs.getString("external_id"), rs.getString("provider"),
                rs.getString("stored_file_path"));
        return new StoredSource(
                rs.getObject("activity_id", UUID.class), activity, rs.getString("title"),
                rs.getString("original_app_id"), instant(rs, "provider_modified_at"),
                rs.getInt("data_quality"), rs.getTimestamp("observed_at").toInstant());
    }

    private static String provider(String raw) {
        String value = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
        if (!value.matches("[A-Z][A-Z0-9_]{1,23}")) {
            throw new IllegalArgumentException("Invalid provider identifier");
        }
        return value;
    }

    private static int quality(String provider) {
        return switch (provider) {
            case Activity.SOURCE_MANUAL -> 10;
            case Activity.SOURCE_IN_APP -> 20;
            default -> 30;
        };
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String bounded(String value, int limit) {
        if (value == null) return null;
        String clean = value.replaceAll("\\p{Cntrl}", " ").strip();
        return clean.length() <= limit ? clean : clean.substring(0, limit);
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Double number(java.math.BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private static Integer integer(Short value) {
        return value == null ? null : value.intValue();
    }

    /** Provider observation plus metadata that must not leak into the canonical activity API. */
    public record StoredSource(
            UUID activityId,
            NewActivity activity,
            String title,
            String originalAppId,
            Instant providerModifiedAt,
            int dataQuality,
            Instant observedAt) {
    }
}
