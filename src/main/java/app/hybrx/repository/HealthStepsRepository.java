package app.hybrx.repository;

import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.dto.HealthStepsView;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Every query includes the authenticated athlete. A sync costs one bounded JDBC batch. */
@Repository
public class HealthStepsRepository {
    private final JdbcTemplate jdbc;

    public HealthStepsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /**
     * I giorni letti, uno per giorno e per provider: la lettura più recente vince.
     *
     * <p>La finestra del giorno non si scrive: serve a controllare che il giorno sia uno di quelli
     * chiesti, e nessuno la rileggeva (scan S-164).
     */
    public void save(UUID userId, String provider, String zone, Instant observedAt,
            List<HealthStepsUpload.Day> days) {
        jdbc.batchUpdate("""
                INSERT INTO health_daily_steps
                    (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, provider, day) DO UPDATE SET
                    time_zone = EXCLUDED.time_zone, steps = EXCLUDED.steps,
                    observed_at = EXCLUDED.observed_at
                WHERE health_daily_steps.observed_at < EXCLUDED.observed_at
                """, days, 7, (statement, day) -> {
                    statement.setObject(1, userId);
                    statement.setString(2, provider);
                    statement.setObject(3, day.date());
                    statement.setString(4, zone);
                    statement.setInt(5, day.steps());
                    statement.setTimestamp(6, Timestamp.from(observedAt));
                });
    }

    public List<HealthStepsView> recent(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps, observed_at
                FROM health_daily_steps WHERE user_id = ?
                ORDER BY day DESC, provider LIMIT 14
                """, HealthStepsRepository::read, userId);
    }

    /**
     * Le stesse letture per il coach: solo se l'atleta ha detto sì al testo che dice che ci vanno.
     *
     * <p>Il blocco del coach arriva al fornitore del modello, e fino al 24/09 la domanda del
     * consenso diceva che i passi non ci entravano (S-130). Il consenso è nella stessa query: un
     * atleta che non ha ancora risposto al testo nuovo ha i suoi passi sulla pagina e niente nel
     * prompt, senza un secondo viaggio al database a ogni domanda.
     */
    public List<HealthStepsView> forTheCoach(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps, observed_at
                FROM health_daily_steps r WHERE r.user_id = ?
                  AND EXISTS (SELECT 1 FROM health_consents c WHERE c.user_id = r.user_id
                              AND c.scope = ? AND c.text_version >= ?)
                ORDER BY day DESC, provider LIMIT 14
                """, HealthStepsRepository::read, userId, HealthConsentRepository.STEPS,
                HealthConsentRepository.TEXT_VERSION);
    }

    private static HealthStepsView read(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new HealthStepsView(row.getString("provider"), row.getObject("day", LocalDate.class),
                row.getString("time_zone"), row.getInt("steps"), row.getTimestamp("observed_at").toInstant());
    }

    /**
     * The freshest day this athlete has, for the home.
     *
     * <p>One row, on the index the table was created with: the home is the page opened several
     * times a day, and a figure on it that costs a scan is a figure that costs it for ever. Ordered
     * by day and then by when it was read, so a day observed from two phones shows the reading the
     * athlete asked for last - never a sum, which would count the same walk twice.
     */
    public java.util.Optional<HealthStepsView> latest(UUID userId) {
        return jdbc.query("""
                SELECT provider, day, time_zone, steps, observed_at
                FROM health_daily_steps WHERE user_id = ?
                ORDER BY day DESC, observed_at DESC LIMIT 1
                """, HealthStepsRepository::read, userId).stream().findFirst();
    }

    public void deleteForUser(UUID userId) {
        jdbc.update("DELETE FROM health_daily_steps WHERE user_id = ?", userId);
    }

    /**
     * Removes at most {@code limit} days older than {@code oldestKept}, whoever they belong to. A
     * slice: the caller loops ({@code SlicedPurge}). S-188: steps are kept twelve months.
     */
    public int deleteBefore(LocalDate oldestKept, int limit) {
        return jdbc.update("""
                DELETE FROM health_daily_steps WHERE ctid IN (
                    SELECT ctid FROM health_daily_steps WHERE day < ? LIMIT ?)
                """, oldestKept, limit);
    }
}
