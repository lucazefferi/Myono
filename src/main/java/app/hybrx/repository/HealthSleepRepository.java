package app.hybrx.repository;

import app.hybrx.dto.HealthReadWindow;
import app.hybrx.dto.HealthSleepUpload;
import app.hybrx.dto.HealthSleepView;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Ogni query nomina l'atleta, e una lettura costa un batch JDBC limitato. Come per i passi. */
@Repository
public class HealthSleepRepository {
    private final JdbcTemplate jdbc;

    public HealthSleepRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void save(UUID userId, String provider, String zone, Instant observedAt,
            List<HealthSleepUpload.Night> nights, Map<LocalDate, HealthReadWindow> windows) {
        jdbc.batchUpdate("""
                INSERT INTO health_sleep_nights
                    (user_id, provider, day, time_zone, period_start, period_end,
                     minutes_asleep, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, provider, day) DO UPDATE SET
                    time_zone = EXCLUDED.time_zone, period_start = EXCLUDED.period_start,
                    period_end = EXCLUDED.period_end, minutes_asleep = EXCLUDED.minutes_asleep,
                    observed_at = EXCLUDED.observed_at
                WHERE health_sleep_nights.observed_at < EXCLUDED.observed_at
                """, nights, 7, (statement, night) -> {
                    var window = windows.get(night.date());
                    statement.setObject(1, userId);
                    statement.setString(2, provider);
                    statement.setObject(3, night.date());
                    statement.setString(4, zone);
                    statement.setTimestamp(5, Timestamp.from(window.start()));
                    statement.setTimestamp(6, Timestamp.from(window.end()));
                    statement.setInt(7, night.minutes());
                    statement.setTimestamp(8, Timestamp.from(observedAt));
                });
    }

    public List<HealthSleepView> recent(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, minutes_asleep, observed_at
                FROM health_sleep_nights WHERE user_id = ?
                ORDER BY day DESC, provider LIMIT 14
                """, HealthSleepRepository::read, userId);
    }

    /** L'ultima notte, per la home: una riga sull'indice con cui la tabella e' nata. */
    public java.util.Optional<HealthSleepView> latest(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, minutes_asleep, observed_at
                FROM health_sleep_nights WHERE user_id = ?
                ORDER BY day DESC, observed_at DESC LIMIT 1
                """, HealthSleepRepository::read, userId).stream().findFirst();
    }

    public void deleteForUser(UUID userId) {
        jdbc.update("DELETE FROM health_sleep_nights WHERE user_id = ?", userId);
    }

    private static HealthSleepView read(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new HealthSleepView(row.getString("provider"), row.getObject("day", LocalDate.class),
                row.getString("time_zone"), row.getInt("minutes_asleep"),
                row.getTimestamp("observed_at").toInstant());
    }
}
