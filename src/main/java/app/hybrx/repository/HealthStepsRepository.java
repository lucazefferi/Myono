package app.hybrx.repository;

import app.hybrx.dto.HealthReadWindow;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.dto.HealthStepsView;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Every query includes the authenticated athlete. A sync costs one bounded JDBC batch. */
@Repository
public class HealthStepsRepository {
    private final JdbcTemplate jdbc;

    public HealthStepsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void save(UUID userId, String provider, String zone, Instant observedAt,
            List<HealthStepsUpload.Day> days, Map<LocalDate, HealthReadWindow> windows) {
        jdbc.batchUpdate("""
                INSERT INTO health_daily_steps
                    (user_id, provider, day, time_zone, period_start, period_end, steps, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, provider, day) DO UPDATE SET
                    time_zone = EXCLUDED.time_zone, period_start = EXCLUDED.period_start,
                    period_end = EXCLUDED.period_end, steps = EXCLUDED.steps,
                    observed_at = EXCLUDED.observed_at
                WHERE health_daily_steps.observed_at < EXCLUDED.observed_at
                """, days, 7, (statement, day) -> {
                    var window = windows.get(day.date());
                    statement.setObject(1, userId);
                    statement.setString(2, provider);
                    statement.setObject(3, day.date());
                    statement.setString(4, zone);
                    statement.setTimestamp(5, Timestamp.from(window.start()));
                    statement.setTimestamp(6, Timestamp.from(window.end()));
                    statement.setInt(7, day.steps());
                    statement.setTimestamp(8, Timestamp.from(observedAt));
                });
    }

    public List<HealthStepsView> recent(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps, observed_at
                FROM health_daily_steps WHERE user_id = ?
                ORDER BY day DESC, provider LIMIT 14
                """, (row, index) -> new HealthStepsView(row.getString("provider"),
                        row.getObject("day", LocalDate.class), row.getString("time_zone"),
                        row.getInt("steps"), row.getTimestamp("observed_at").toInstant()), userId);
    }

    public void deleteForUser(UUID userId) {
        jdbc.update("DELETE FROM health_daily_steps WHERE user_id = ?", userId);
    }
}
