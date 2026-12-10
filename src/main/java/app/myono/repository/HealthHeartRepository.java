package app.myono.repository;

import app.myono.dto.HealthHeartUpload;
import app.myono.dto.HealthHeartView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The days of resting heart rate and HRV from the phone (V278). Every query names the athlete, like the sleep's. */
@Repository
public class HealthHeartRepository {
    private final JdbcTemplate jdbc;

    public HealthHeartRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /**
     * One row per day and provider; the latest read wins, only when it changes a figure (10/12), and a value the phone did
     * not send leaves the stored one.
     */
    public void save(UUID userId, String provider, String zone, Instant observedAt, List<HealthHeartUpload.Day> days) {
        jdbc.batchUpdate("""
                INSERT INTO health_heart_days (user_id, provider, day, time_zone, resting_bpm, hrv_ms, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, provider, day) DO UPDATE SET
                    time_zone = EXCLUDED.time_zone,
                    resting_bpm = COALESCE(EXCLUDED.resting_bpm, health_heart_days.resting_bpm),
                    hrv_ms = COALESCE(EXCLUDED.hrv_ms, health_heart_days.hrv_ms),
                    observed_at = EXCLUDED.observed_at
                WHERE health_heart_days.observed_at < EXCLUDED.observed_at
                  AND (health_heart_days.time_zone IS DISTINCT FROM EXCLUDED.time_zone
                    OR COALESCE(EXCLUDED.resting_bpm, health_heart_days.resting_bpm)
                        IS DISTINCT FROM health_heart_days.resting_bpm
                    OR COALESCE(EXCLUDED.hrv_ms, health_heart_days.hrv_ms) IS DISTINCT FROM health_heart_days.hrv_ms)
                """, days, 7, (statement, day) -> {
                    statement.setObject(1, userId);
                    statement.setString(2, provider);
                    statement.setObject(3, day.date());
                    statement.setString(4, zone);
                    setOrNull(statement, 5, day.restingBpm());
                    setOrNull(statement, 6, day.hrvMs());
                    statement.setTimestamp(7, Timestamp.from(observedAt));
                });
    }

    /**
     * The last fourteen rows for the coach (seven days with two phones), only under a consent to a text that says they reach it, in the same query
     * (as {@code HealthSleepRepository.forTheCoach}, S-130).
     */
    public List<HealthHeartView> forTheCoach(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, resting_bpm, hrv_ms
                FROM health_heart_days r WHERE r.user_id = ?
                  AND EXISTS (SELECT 1 FROM health_consents c WHERE c.user_id = r.user_id
                              AND c.scope = ? AND c.text_version >= ?)
                ORDER BY day DESC, provider LIMIT 14
                """, HealthHeartRepository::read, userId, HealthConsentRepository.HEART,
                HealthConsentRepository.STILL_VALID_FROM);
    }

    public void deleteForUser(UUID userId) {
        jdbc.update("DELETE FROM health_heart_days WHERE user_id = ?", userId);
    }

    /** At most {@code limit} days older than {@code oldestKept}, whoever they belong to: a slice for {@code SlicedPurge}. */
    public int deleteBefore(LocalDate oldestKept, int limit) {
        return jdbc.update("""
                DELETE FROM health_heart_days WHERE ctid IN (
                    SELECT ctid FROM health_heart_days WHERE day < ? LIMIT ?)
                """, oldestKept, limit);
    }

    private static void setOrNull(java.sql.PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.SMALLINT);
        } else {
            statement.setInt(index, value);
        }
    }

    private static HealthHeartView read(ResultSet row, int index) throws SQLException {
        return new HealthHeartView(row.getString("provider"), row.getObject("day", LocalDate.class),
                row.getObject("resting_bpm", Integer.class), row.getObject("hrv_ms", Integer.class));
    }
}
