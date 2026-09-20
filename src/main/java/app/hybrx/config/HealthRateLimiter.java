package app.hybrx.config;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Database-backed health API budget shared by every application replica. */
@Component
public class HealthRateLimiter {
    private final JdbcTemplate jdbc;

    public HealthRateLimiter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean tryConsume(UUID userId, String scope, int capacity) {
        if (userId == null || scope == null || !scope.matches("[a-z]{1,16}")
                || capacity < 1 || capacity > 100) {
            throw new IllegalArgumentException("Invalid health rate-limit key");
        }
        Boolean allowed = jdbc.queryForObject("""
                WITH expired AS (
                    DELETE FROM health_request_limits
                    WHERE window_start < now() - interval '2 hours'
                ), consumed AS (
                    INSERT INTO health_request_limits (user_id, scope, window_start, request_count)
                    VALUES (?, ?, date_trunc('minute', now()), 1)
                    ON CONFLICT (user_id, scope, window_start)
                    DO UPDATE SET request_count = health_request_limits.request_count + 1
                    WHERE health_request_limits.request_count < ?
                    RETURNING 1
                )
                SELECT EXISTS (SELECT 1 FROM consumed)
                """, Boolean.class, userId, scope, capacity);
        return Boolean.TRUE.equals(allowed);
    }
}
