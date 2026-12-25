package app.myono.repository;

import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
            activity_id, provider, external_id,
            start_time, sport_type, title, duration_s, moving_time_s, distance_m,
            avg_hr, max_hr, avg_pace_s_km, avg_power_w, max_power_w, avg_cadence,
            elevation_gain_m, calories, training_load, data_quality, observed_at, device_brand
            """;

    /**
     * The gym session behind activity {@code a}, as text, or null. For a query that calls
     * {@code activities} "a".
     *
     * <p>The session's own observation, {@code IN_APP}, and not the row: when the watch's workout
     * arrived first - the athlete stops the watch, opens Myono to press «Termina», and the page syncs
     * Health Connect on the way in - the session is merged into the watch's row, which keeps its own
     * source and id, and the session id lives only here. Four places read the row, and all four broke
     * the same way: the history listed the workout twice, the story card could not find it, the home
     * said «tonnage not recorded», and deleting it from the home left the session (scan round 3,
     * C-1). The row is still read as a fallback, for an in-app row no observation was ever written
     * for. Compared as text, never cast: {@code external_id} also holds ids like "en-3".
     */
    public static final String SESSION_BEHIND_A = """
            COALESCE((SELECT src.external_id FROM activity_sources src
                       WHERE src.user_id = a.user_id AND src.activity_id = a.id
                         AND src.provider = 'IN_APP'
                       ORDER BY src.observed_at LIMIT 1),
                     CASE WHEN a.source = 'IN_APP' THEN a.external_id END)""";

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
        // Acquiring the lock is the result: the query runs it, and there is nothing to read.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, key);
    }

    /** The gym session behind one activity, by {@link #SESSION_BEHIND_A}; empty when there is none. */
    public Optional<UUID> sessionBehind(UUID userId, UUID activityId) {
        return jdbc.query("SELECT " + SESSION_BEHIND_A
                        + " AS session FROM activities a WHERE a.user_id = ? AND a.id = ?",
                        (rs, row) -> rs.getString("session"), userId, activityId)
                .stream()
                // A workout with no session behind it is a row with a null in it, and findFirst()
                // on a null throws: that was every import deleted from the home.
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .flatMap(ActivitySourceRepository::asSessionId);
    }

    /** {@link #sessionBehind} for the activities that start in a window, in one read: the session by activity, where there is one. */
    public Map<UUID, UUID> sessionsBehind(UUID userId, Instant from, Instant to) {
        Map<UUID, UUID> sessions = new HashMap<>();
        jdbc.query("SELECT a.id, " + SESSION_BEHIND_A
                + " AS session FROM activities a WHERE a.user_id = ? AND a.start_time BETWEEN ? AND ?", rs -> {
                    String session = rs.getString("session");
                    if (session != null) {
                        UUID activity = rs.getObject("id", UUID.class);
                        asSessionId(session).ifPresent(id -> sessions.put(activity, id));
                    }
                }, userId, Timestamp.from(from), Timestamp.from(to));
        return sessions;
    }

    /**
     * A session id read back from text, or empty. A value that is not a UUID yields nothing rather
     * than an exception: a malformed row must not take a page down.
     */
    public static Optional<UUID> asSessionId(String text) {
        if (text == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException notAUuid) {
            return Optional.empty();
        }
    }

    /**
     * La riga di {@code activities} che una seduta di palestra fatta qui ha scritto: il contrario di
     * {@link #sessionBehind}, con le stesse due strade - la sua osservazione {@code IN_APP}, o una riga di prima di V88
     * che porta la seduta in {@code source}/{@code external_id}. Serve alla pagina della seduta, che carica sulla riga
     * un file .FIT o gli screenshot dell'orologio (24/10). Vuota per una seduta che non e' finita, o di un altro atleta.
     */
    public Optional<UUID> activityOf(UUID userId, UUID sessionId) {
        String session = sessionId.toString();
        List<UUID> ids = jdbc.query("""
                SELECT activity_id FROM activity_sources
                WHERE user_id = ? AND provider = 'IN_APP' AND external_id = ?
                UNION ALL
                SELECT id FROM activities
                WHERE user_id = ? AND source = 'IN_APP' AND external_id = ?
                LIMIT 1
                """, (rs, row) -> rs.getObject(1, UUID.class), userId, session, userId, session);
        return ids.stream().findFirst();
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

    /**
     * What this provider already sent, by its own id, with the workout each one belongs to.
     *
     * <p>One bounded query for an upload batch, instead of an idempotency lookup per workout. It
     * returns the values and not only the ids since 24/09: the phone reads the last thirty days every
     * time, and a workout already on file can come back with a value it did not have - the power a
     * permission granted later lets it read - which fills the gap instead of being skipped
     * ({@code ActivityService.fillGaps}).
     */
    public Map<String, Observed> findObserved(UUID userId, String provider,
            Collection<String> externalIds) {
        if (externalIds == null || externalIds.isEmpty()) return Map.of();
        if (externalIds.size() > 100) throw new IllegalArgumentException("Too many provider ids");
        Map<String, Observed> observed = new HashMap<>();
        // Un array, non un «?» per id: il testo resta una costante (SqlArrays).
        jdbc.query("SELECT " + SELECT_COLUMNS + """
                FROM activity_sources
                WHERE user_id = ? AND provider = ? AND external_id = ANY(CAST(? AS text[]))
                """, (ResultSet rs) -> {
            observed.put(rs.getString("external_id"), new Observed(
                    rs.getObject("activity_id", UUID.class), map(rs, 0).activity()));
        }, userId, provider(provider), externalIds.toArray(String[]::new));
        return observed;
    }

    /**
     * La marca di ogni allenamento di un invio del telefono, sulla sua osservazione (05/12, Luca: <i>«Etichetta
     * myono+salute o myono+garmin, myono+suunto ecc»</i>): una chiave di {@link app.myono.model.DeviceBrand}, o null per
     * un'app che il telefono non riconosce. Un'istruzione sola per il lotto, con due array, e solo dove cambia: il
     * telefono rilegge trenta giorni a ogni apertura, e quasi sempre non cambia niente. Un'osservazione che non c'è - una
     * seconda app dello stesso telefono unita all'allenamento senza una riga sua - non si crea qui.
     *
     * @param brands la marca per id dell'allenamento; senza null: un'app di prima, che la marca non la manda, non
     *     toglie quella scritta da un'app nuova
     */
    public void writeBrands(UUID userId, String provider, Map<String, String> brands) {
        if (brands == null || brands.isEmpty()) {
            return;
        }
        if (brands.size() > 100) {
            throw new IllegalArgumentException("Too many provider ids");
        }
        String[] ids = brands.keySet().toArray(String[]::new);
        String[] keys = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            keys[i] = brands.get(ids[i]);
            if (app.myono.model.DeviceBrand.ofId(keys[i]).isEmpty()) {
                throw new IllegalArgumentException("Unknown device brand");
            }
        }
        jdbc.update("""
                UPDATE activity_sources s SET device_brand = b.brand
                FROM unnest(CAST(? AS text[]), CAST(? AS text[])) AS b(external_id, brand)
                WHERE s.user_id = ? AND s.provider = ? AND s.external_id = b.external_id
                  AND s.device_brand IS DISTINCT FROM b.brand
                """, ids, keys, userId, provider(provider));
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
        record(userId, activityId, source, null);
    }

    public void record(UUID userId, UUID activityId, NewActivity source, String title) {
        String provider = provider(source.source());
        int changed = jdbc.update("""
                INSERT INTO activity_sources (
                    id, user_id, activity_id, provider, external_id, start_time, sport_type,
                    title, duration_s, moving_time_s, distance_m, avg_hr, max_hr, avg_pace_s_km,
                    avg_power_w, max_power_w, avg_cadence, elevation_gain_m, calories,
                    training_load, data_quality, observed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (user_id, provider, external_id) WHERE external_id IS NOT NULL
                DO UPDATE SET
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
                    data_quality = EXCLUDED.data_quality,
                    observed_at = now()
                WHERE activity_sources.activity_id = EXCLUDED.activity_id
                """,
                UUID.randomUUID(), userId, activityId, provider, blankToNull(source.externalId()),
                timestamp(source.startTime()),
                source.sportType(),
                bounded(title, 120), source.durationSeconds(), source.movingTimeSeconds(),
                source.distanceMeters(), source.avgHeartRate(), source.maxHeartRate(),
                source.avgPaceSecondsPerKm(), source.avgPowerWatts(), source.maxPowerWatts(),
                source.avgCadence(), source.elevationGainMeters(), source.calories(),
                source.trainingLoad(), quality(provider));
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
        NewActivity source = NewActivity.of(activity);
        try {
            record(activity.getUserId(), activity.getId(), source, activity.getTitle());
        } catch (DataIntegrityViolationException concurrentInsert) {
            // V89 makes the invariant atomic. Another transaction may have inserted the primary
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

    /**
     * The sources this athlete's workouts were imported from: every one but Myono, the athlete's hand and a screenshot. Also
     * read from the workouts themselves, for the rows written before the observations existed (V88).
     */
    public List<String> importedProviders(UUID userId) {
        return jdbc.queryForList("""
                SELECT provider FROM activity_sources WHERE user_id = ? AND provider NOT IN ('IN_APP', 'MANUAL', 'PHOTO')
                UNION
                SELECT source FROM activities WHERE user_id = ? AND source NOT IN ('IN_APP', 'MANUAL', 'PHOTO')
                ORDER BY 1
                """, String.class, userId, userId);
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

    /**
     * Which of these workouts no provider sees any more: the ones to delete rather than rebuild.
     *
     * <p>One query for the lot, because the caller is the withdrawal of a whole source and a thousand
     * workouts asked about one by one were a thousand round trips (scan, giro 4, S-196).
     */
    public List<UUID> unobserved(UUID userId, Collection<UUID> activityIds) {
        if (activityIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                    SELECT a.id FROM activities a
                     WHERE a.user_id = ? AND a.id = ANY(?)
                       AND NOT EXISTS (SELECT 1 FROM activity_sources s
                                        WHERE s.user_id = a.user_id AND s.activity_id = a.id)
                    """, statement -> {
            var connection = statement.getConnection();
            statement.setObject(1, userId);
            statement.setArray(2, connection.createArrayOf("uuid", activityIds.toArray()));
        }, (rs, row) -> rs.getObject(1, UUID.class));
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
                rs.getString("external_id"), rs.getString("provider"));
        return new StoredSource(
                activity, rs.getString("title"), rs.getString("device_brand"));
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
            // Letta da una foto: sopra a quello scritto a mano, sotto a qualunque dispositivo (10/10).
            case Activity.SOURCE_PHOTO -> 15;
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

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }


    /** One provider's observation, with the workout it belongs to. */
    public record Observed(UUID activityId, NewActivity activity) {
    }

    /**
     * One provider's observation of an activity, with the title it gave it. The query still selects
     * the columns it orders by and the provider metadata beside them; nothing reads those back.
     */
    public record StoredSource(
            NewActivity activity,
            String title,
            /** La marca dell'app che l'ha registrato, per un allenamento del telefono ({@link #writeBrands}), o null. */
            String brand) {
        /** Senza la marca: tutte le fonti che non sono il telefono, e le prove che non la guardano. */
        public StoredSource(NewActivity activity, String title) {
            this(activity, title, null);
        }
    }
}
