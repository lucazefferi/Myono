package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.config.HealthRateLimiter;
import app.hybrx.repository.RememberedDeviceRepository;
import app.hybrx.repository.StravaEventQueue;

/**
 * Le pulizie notturne cancellano a fette, e ogni fetta è SQL che PostgreSQL esegue (scan, giro 3,
 * S-182).
 *
 * <p>Erano un {@code DELETE} solo: con {@code statement_timeout} a trenta secondi un arretrato
 * grande falliva ogni notte. Le fette sono scritte con {@code ctid IN (SELECT ctid ... LIMIT ?)},
 * perché tre di queste tabelle non hanno un id da mettere nel {@code LIMIT}: qui si vede che una
 * fetta di due toglie due righe, la successiva quelle rimaste, e che le righe giovani restano.
 */
@SpringBootTest
@RequiresDocker
class ThePurgesCutInSlicesIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RememberedDeviceRepository devices;
    @Autowired
    private StravaEventQueue receipts;
    @Autowired
    private HealthRateLimiter healthLimits;

    private final Instant now = Instant.now();

    @Test
    @DisplayName("i dispositivi ricordati vecchi vanno via due alla volta, i recenti restano")
    void rememberedDevices() {
        String who = "slices-" + UUID.randomUUID() + "@example.com";
        for (int i = 0; i < 3; i++) {
            device(who, "old-" + i + who.hashCode(), now.minus(Duration.ofDays(40)));
        }
        device(who, "new" + who.hashCode(), now);
        Instant cutoff = now.minus(Duration.ofDays(30));

        assertThat(devices.deleteUnusedBefore(cutoff, 2)).isEqualTo(2);
        assertThat(devices.deleteUnusedBefore(cutoff, 2)).isEqualTo(1);
        assertThat(devices.deleteUnusedBefore(cutoff, 2)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM persistent_logins WHERE username = ?",
                Integer.class, who)).isEqualTo(1);
    }

    @Test
    @DisplayName("le ricevute di Strava: le chiuse vecchie a fette, le PENDING senza connessione a fette")
    void stravaReceipts() {
        long athlete = 900_000_000L + (UUID.randomUUID().hashCode() & 0xffff);
        for (int i = 0; i < 3; i++) {
            receipt(athlete, "DONE", now.minus(Duration.ofDays(30)));
            receipt(athlete, "PENDING", now);
        }
        receipt(athlete, "DONE", now);

        assertThat(receipts.purgeSettledBefore(now.minus(Duration.ofDays(7)), 2)).isEqualTo(2);
        assertThat(receipts.purgeSettledBefore(now.minus(Duration.ofDays(7)), 2)).isEqualTo(1);
        assertThat(receipts.purgeOrphanedPending(2)).isEqualTo(2);
        assertThat(receipts.purgeOrphanedPending(2)).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM provider_events WHERE provider_user_id = ?", Integer.class, athlete))
                .as("resta la ricevuta chiusa di oggi")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("i contatori scaduti della salute vanno via tutti, quelli dell'ora restano")
    void healthWindows() {
        UUID athlete = ItUsers.insert(jdbc, "slices");
        window(athlete, "steps", now.minus(Duration.ofHours(5)));
        window(athlete, "workouts", now.minus(Duration.ofHours(5)));
        window(athlete, "sleep", now);

        healthLimits.purgeExpiredWindows();

        assertThat(jdbc.queryForList("SELECT scope FROM health_request_limits WHERE user_id = ?",
                String.class, athlete)).containsExactly("sleep");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private void device(String username, String series, Instant lastUsed) {
        jdbc.update("INSERT INTO persistent_logins (username, series, token, last_used) VALUES (?, ?, 't', ?)",
                username, series.substring(0, Math.min(64, series.length())), Timestamp.from(lastUsed));
    }

    private void receipt(long athlete, String status, Instant receivedAt) {
        jdbc.update("""
                INSERT INTO provider_events (dedup_key, provider, provider_user_id, external_object_id,
                                             event_type, received_at, status)
                VALUES (?, 'STRAVA', ?, 1, 'activity:create', ?, ?)""",
                UUID.randomUUID().toString(), athlete, Timestamp.from(receivedAt), status);
    }

    private void window(UUID athlete, String scope, Instant start) {
        jdbc.update("INSERT INTO health_request_limits (user_id, scope, window_start, request_count) VALUES (?, ?, ?, 1)",
                athlete, scope, Timestamp.from(start));
    }
}
