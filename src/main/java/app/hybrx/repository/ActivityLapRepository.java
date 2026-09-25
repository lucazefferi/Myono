package app.hybrx.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.ActivityLap;

/**
 * I lap di un allenamento ({@code activity_laps}): scritti una volta, letti dalla sua pagina.
 *
 * <p><b>Vince la prima fonte</b>, come per le serie secondo per secondo ({@code TelemetryIntake}): un
 * {@code .FIT} caricato dopo Strava, o Strava dopo un {@code .FIT}, troverebbe i lap già scritti, e
 * due serie mescolate darebbero una tabella che non corrisponde a nessun orologio. La domanda «ne ha
 * già?» e la scrittura stanno sotto lo stesso lucchetto per allenamento delle serie.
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
     * @return quanti ne ha scritti: zero se c'erano già, o se non ce n'era nessuno di buono
     */
    @Transactional
    public int writeIfNone(UUID userId, UUID activityId, List<ActivityLap> laps) {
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
            return 0;
        }
        jdbc.batchUpdate("""
                INSERT INTO activity_laps (user_id, activity_id, lap_index, elapsed_s, distance_m)
                VALUES (?, ?, ?, ?, ?)
                """, kept, kept.size(), (ps, lap) -> {
            ps.setObject(1, userId);
            ps.setObject(2, activityId);
            ps.setShort(3, (short) lap.index());
            ps.setBigDecimal(4, BigDecimal.valueOf(lap.elapsedSeconds()).setScale(1, java.math.RoundingMode.HALF_UP));
            ps.setBigDecimal(5, lap.distanceMeters() == null ? null
                    : BigDecimal.valueOf(lap.distanceMeters()).setScale(1, java.math.RoundingMode.HALF_UP));
        });
        return kept.size();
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

    /** Se l'allenamento ha già i suoi lap: chiesto prima di spendere una chiamata a Strava. */
    public boolean hasLaps(UUID activityId, UUID userId) {
        Boolean found = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM activity_laps WHERE activity_id = ? AND user_id = ?)",
                Boolean.class, activityId, userId);
        return Boolean.TRUE.equals(found);
    }
}
