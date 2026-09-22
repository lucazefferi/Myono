package app.hybrx.config;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Database-backed health API budget shared by every application replica. */
@Component
public class HealthRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(HealthRateLimiter.class);

    private final JdbcTemplate jdbc;

    public HealthRateLimiter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean tryConsume(UUID userId, String scope, int capacity) {
        if (userId == null || scope == null || !scope.matches("[a-z]{1,16}")
                || capacity < 1 || capacity > 100) {
            throw new IllegalArgumentException("Invalid health rate-limit key");
        }
        // No purge here. It used to delete the expired minutes on the way past, which is a write
        // in front of every health request - WAL and vacuum work charged to the athlete waiting for
        // an answer, to keep a table of a few rows tidy. The nightly job does it now
        // (NightlyJobs.purgeHealthRequestLimits), and the rows in between cost nothing: they are
        // never read, because the key carries the minute.
        Boolean allowed = jdbc.queryForObject("""
                WITH consumed AS (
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

    /**
     * Drops the counters nobody can reach any more, once a night rather than on every request.
     *
     * <p>A row is one athlete, one scope and one minute, and it stops being read the moment that
     * minute ends — the primary key names it. The purge used to ride along inside the limiter's own
     * statement, which put a write in front of every health request: WAL and autovacuum work
     * charged to the athlete waiting for an answer, to keep a table of a few rows tidy. Here it
     * costs one statement at four in the morning and nothing at all in the request path.
     *
     * <p>Here and not in {@code NightlyJobs} because this class owns the table, the same way
     * {@code StravaEventPoller} keeps its own receipts. Two hours of slack before deleting, so a
     * clock skew between replicas cannot hand somebody a fresh allowance.
     */
    /**
     * Toglie i contatori di un atleta, quando l'account viene cancellato.
     *
     * <p>Questa tabella e' l'unica con un {@code user_id} che <b>nessuna cascata raggiunge</b>: non
     * ha una chiave esterna, ed e' voluto — un vincolo qui si pagherebbe su una scrittura che sta
     * nel percorso di ogni richiesta dal telefono. Il prezzo di quella scelta e' questa riga, e va
     * chiamata dalla cancellazione dell'account invece di lasciar fare al purge notturno: quello
     * sarebbe arrivato lo stesso entro il giorno, ma <i>«sono stati cancellati tutti i tuoi
     * dati»</i> non puo' avere un asterisco.
     *
     * <p>Una sola istruzione su una tabella minuscola, con {@code user_id} in testa alla chiave
     * primaria: costa come niente anche con molti iscritti.
     */
    public void forget(UUID userId) {
        jdbc.update("DELETE FROM health_request_limits WHERE user_id = ?", userId);
    }

    @Scheduled(cron = "${app.health.limits-purge-cron:0 45 3 * * *}", zone = "Europe/Rome")
    public void purgeExpiredWindows() {
        int gone = jdbc.update(
                "DELETE FROM health_request_limits WHERE window_start < now() - interval '2 hours'");
        if (gone > 0) {
            log.info("Purged {} expired health rate-limit windows", gone);
        }
    }
}
