package app.myono.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivityLap;

/**
 * I lap di un allenamento ({@code activity_laps}): scritti una volta, letti dalla sua pagina.
 *
 * <p><b>Vince la prima fonte</b>, come per le serie secondo per secondo ({@code TelemetryIntake}): un
 * {@code .FIT} caricato dopo il telefono, o il telefono dopo un {@code .FIT}, troverebbe i lap già scritti, e
 * due serie mescolate darebbero una tabella che non corrisponde a nessun orologio. La domanda «ne ha
 * già?» e la scrittura stanno sotto lo stesso lucchetto per allenamento delle serie.
 *
 * <p><b>E ogni lap sa da che fonte viene</b> (V121): dal 25/09 arrivano anche dal telefono, e togliere
 * una fonte - «cancella i dati del telefono» - toglie i suoi lap anche da un
 * allenamento che resta perché un'altra fonte l'aveva visto.
 */
@Repository
public class ActivityLapRepository {

    private final JdbcTemplate jdbc;

    public ActivityLapRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Scrive i lap di un allenamento che non ne ha ancora, puliti da {@link ActivityLap#keep}.
     *
     * <p>Il primo arrivato vince, tranne una foto (10/10): i giri letti dallo screen di un orologio lasciano il posto a
     * quelli del dispositivo che arriva dopo - <i>«se arriva allenamento da fonte esterna vince lui»</i> - e a quelli di
     * una lettura nuova della stessa corsa, che l'atleta ha confermato.
     *
     * @param source la fonte che li ha portati, come la scrive {@code activity_sources}: {@code FIT_UPLOAD},
     *        {@code HEALTH_CONNECT}, {@code HEALTHKIT}, {@code PHOTO}
     * @return quanti ne ha scritti: zero se c'erano già, o se non ce n'era nessuno di buono
     */
    @Transactional
    public int writeIfNone(UUID userId, UUID activityId, String source, List<ActivityLap> laps) {
        List<ActivityLap> kept = ActivityLap.keep(laps);
        if (kept.isEmpty()) {
            return 0;
        }
        jdbc.query("SELECT pg_advisory_xact_lock(?)", resultSet -> null,
                activityId.getMostSignificantBits() ^ activityId.getLeastSignificantBits());
        Integer already = jdbc.queryForObject(
                "SELECT count(*) FROM activity_laps WHERE activity_id = ? AND user_id = ?",
                Integer.class, activityId, userId);
        if (already != null && already > 0) {
            if (!onlyFromAPhoto(userId, activityId, already)) {
                return 0;
            }
            deleteFrom(userId, activityId, PHOTO);
        }
        jdbc.batchUpdate("""
                INSERT INTO activity_laps (user_id, activity_id, lap_index, elapsed_s, distance_m, source)
                VALUES (?, ?, ?, ?, ?, ?)
                """, kept, kept.size(), (ps, lap) -> {
            ps.setObject(1, userId);
            ps.setObject(2, activityId);
            ps.setShort(3, (short) lap.index());
            ps.setBigDecimal(4, BigDecimal.valueOf(lap.elapsedSeconds()).setScale(1, java.math.RoundingMode.HALF_UP));
            ps.setBigDecimal(5, lap.distanceMeters() == null ? null
                    : BigDecimal.valueOf(lap.distanceMeters()).setScale(1, java.math.RoundingMode.HALF_UP));
            ps.setString(6, named(source));
        });
        return kept.size();
    }

    /**
     * Quali di questi allenamenti dell'atleta hanno già i lap: una query per sincronizzazione del
     * telefono, invece di un lucchetto e un conteggio per ognuno dei trenta giorni che rilegge.
     */
    public Set<UUID> withLaps(UUID userId, Collection<UUID> activityIds) {
        if (activityIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.query("""
                    SELECT DISTINCT activity_id FROM activity_laps
                    WHERE user_id = ? AND activity_id = ANY (?)
                    """, statement -> {
            var connection = statement.getConnection();
            statement.setObject(1, userId);
            statement.setArray(2, connection.createArrayOf("uuid", activityIds.toArray()));
        }, (rs, row) -> rs.getObject(1, UUID.class)));
    }

    /**
     * Quanti giri ha scritto una fonte per questo atleta da {@code since}: il tetto dei giri dal telefono
     * ({@code HealthWorkoutService.MOST_LAPS_PER_MONTH}, 14/11), contato qui perché un contatore in memoria riparte da zero
     * a ogni rilascio (S-244). L'indice di V231 lo regge.
     */
    public long writtenSince(UUID userId, String source, java.time.Instant since) {
        Long written = jdbc.queryForObject(WRITTEN_SINCE, Long.class, userId, named(source),
                java.sql.Timestamp.from(since));
        return written == null ? 0 : written;
    }

    private static final String WRITTEN_SINCE =
            "SELECT count(*) FROM activity_laps WHERE user_id = ? AND source = ? AND created_at > ?";

    /** Toglie i lap che una fonte ha portato a questo atleta, su tutti i suoi allenamenti. */
    public int deleteFrom(UUID userId, String source) {
        return jdbc.update("DELETE FROM activity_laps WHERE user_id = ? AND source = ?", userId,
                named(source));
    }

    /** Toglie i lap che una fonte ha portato a un allenamento solo. */
    public int deleteFrom(UUID userId, UUID activityId, String source) {
        return jdbc.update("DELETE FROM activity_laps WHERE user_id = ? AND activity_id = ? AND source = ?",
                userId, activityId, named(source));
    }

    /** I giri letti da una foto: li sostituisce qualunque dispositivo. */
    private static final String PHOTO = app.myono.model.Activity.SOURCE_PHOTO;

    /** Se i giri che l'allenamento ha sono tutti letti da una foto. */
    private boolean onlyFromAPhoto(UUID userId, UUID activityId, int already) {
        Integer fromAPhoto = jdbc.queryForObject(
                "SELECT count(*) FROM activity_laps WHERE activity_id = ? AND user_id = ? AND source = ?",
                Integer.class, activityId, userId, PHOTO);
        return fromAPhoto != null && fromAPhoto == already;
    }

    /** La fonte come la scrive {@code activity_sources}: maiuscola, come {@code ActivitySourceRepository}. */
    private static String named(String source) {
        return source == null ? null : source.strip().toUpperCase(java.util.Locale.ROOT);
    }

    /** I lap di un allenamento dell'atleta, in ordine; vuota per uno che non è suo. */
    public List<ActivityLap> find(UUID activityId, UUID userId) {
        return jdbc.query("""
                SELECT lap_index, elapsed_s, distance_m FROM activity_laps
                WHERE activity_id = ? AND user_id = ?
                ORDER BY lap_index
                """, (rs, row) -> {
            BigDecimal distance = rs.getBigDecimal("distance_m");
            return new ActivityLap(rs.getShort("lap_index"), rs.getBigDecimal("elapsed_s").doubleValue(),
                    distance == null ? null : distance.doubleValue());
        }, activityId, userId);
    }

    /**
     * I lap di più allenamenti dell'atleta, in una query sola: il coach li legge per gli allenamenti
     * di un giorno o per gli ultimi dieci, e una query per allenamento è il difetto di partenza.
     */
    public Map<UUID, List<ActivityLap>> findAll(UUID userId, Collection<UUID> activityIds) {
        if (activityIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<ActivityLap>> byWorkout = new LinkedHashMap<>();
        jdbc.query("""
                    SELECT activity_id, lap_index, elapsed_s, distance_m FROM activity_laps
                    WHERE user_id = ? AND activity_id = ANY (?)
                    ORDER BY activity_id, lap_index
                    """, statement -> {
            var connection = statement.getConnection();
            statement.setObject(1, userId);
            statement.setArray(2, connection.createArrayOf("uuid", activityIds.toArray()));
        }, rs -> {
            BigDecimal distance = rs.getBigDecimal("distance_m");
            byWorkout.computeIfAbsent(rs.getObject("activity_id", UUID.class), id -> new java.util.ArrayList<>())
                    .add(new ActivityLap(rs.getShort("lap_index"), rs.getBigDecimal("elapsed_s").doubleValue(),
                            distance == null ? null : distance.doubleValue()));
        });
        return byWorkout;
    }
}
