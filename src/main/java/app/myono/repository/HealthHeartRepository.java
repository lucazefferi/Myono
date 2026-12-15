package app.myono.repository;

import app.myono.dto.HealthHeartUpload;
import app.myono.dto.HealthHeartView;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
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
                INSERT INTO health_heart_days
                    (user_id, provider, day, time_zone, resting_bpm, hrv_ms, bands, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, provider, day) DO UPDATE SET
                    time_zone = EXCLUDED.time_zone,
                    resting_bpm = COALESCE(EXCLUDED.resting_bpm, health_heart_days.resting_bpm),
                    hrv_ms = COALESCE(EXCLUDED.hrv_ms, health_heart_days.hrv_ms),
                    bands = COALESCE(EXCLUDED.bands, health_heart_days.bands),
                    observed_at = EXCLUDED.observed_at
                WHERE health_heart_days.observed_at < EXCLUDED.observed_at
                  AND (health_heart_days.time_zone IS DISTINCT FROM EXCLUDED.time_zone
                    OR COALESCE(EXCLUDED.resting_bpm, health_heart_days.resting_bpm)
                        IS DISTINCT FROM health_heart_days.resting_bpm
                    OR COALESCE(EXCLUDED.hrv_ms, health_heart_days.hrv_ms) IS DISTINCT FROM health_heart_days.hrv_ms
                    OR COALESCE(EXCLUDED.bands, health_heart_days.bands) IS DISTINCT FROM health_heart_days.bands)
                """, days, 7, (statement, day) -> {
                    statement.setObject(1, userId);
                    statement.setString(2, provider);
                    statement.setObject(3, day.date());
                    statement.setString(4, zone);
                    setOrNull(statement, 5, day.restingBpm());
                    setOrNull(statement, 6, day.hrvMs());
                    statement.setString(7, app.myono.dto.PhoneShapesText.bands(day.bands()));
                    statement.setTimestamp(8, Timestamp.from(observedAt));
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

    /**
     * The two-hour slots of {@code yesterday} and the day after, from the phone that read them last (15/12): the home's
     * last twenty-four hours and the heart page. At most four rows, on the index of V278.
     */
    public java.util.Optional<TwoDays> bandsFrom(UUID userId, LocalDate yesterday) {
        List<Object[]> rows = jdbc.query("""
                SELECT provider, day, bands, resting_bpm FROM health_heart_days
                WHERE user_id = ? AND day BETWEEN ? AND ? AND bands IS NOT NULL
                ORDER BY observed_at DESC LIMIT 4
                """, (row, index) -> new Object[] {row.getString("provider"), row.getObject("day", LocalDate.class),
                        row.getString("bands"), row.getObject("resting_bpm", Integer.class)},
                userId, yesterday, yesterday.plusDays(1));
        if (rows.isEmpty()) {
            return java.util.Optional.empty();
        }
        String provider = (String) rows.get(0)[0];
        List<app.myono.dto.PhoneShapesText.Band> before = List.of();
        List<app.myono.dto.PhoneShapesText.Band> today = List.of();
        Integer resting = null;
        for (Object[] row : rows) {
            if (!provider.equals(row[0])) {
                continue;
            }
            var bands = app.myono.dto.PhoneShapesText.bands((String) row[2]);
            if (yesterday.equals(row[1])) {
                before = bands;
            } else {
                today = bands;
                resting = (Integer) row[3];
            }
        }
        return java.util.Optional.of(new TwoDays(provider, before, today, resting));
    }

    /** Yesterday's and today's slots of one provider, each twelve long or empty, and today's resting rate. */
    public record TwoDays(String provider, List<app.myono.dto.PhoneShapesText.Band> yesterday,
            List<app.myono.dto.PhoneShapesText.Band> today, Integer resting) {
        public TwoDays {
            yesterday = yesterday == null ? null : Collections.unmodifiableList(new ArrayList<>(yesterday));
            today = today == null ? null : Collections.unmodifiableList(new ArrayList<>(today));
        }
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
