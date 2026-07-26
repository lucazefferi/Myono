package app.koraei.repository;

import app.koraei.dto.StravaConnection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Small explicit JDBC repository: every user-facing lookup includes the tenant id. */
@Repository
public class StravaConnectionRepository {

    private final JdbcTemplate jdbc;

    public StravaConnectionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<StravaConnection> findForUser(UUID userId) {
        return jdbc.query("SELECT * FROM provider_connections WHERE user_id = ? AND provider = 'STRAVA'",
                this::map, userId).stream().findFirst();
    }

    public Optional<StravaConnection> findByAthleteId(long athleteId) {
        return jdbc.query("SELECT * FROM provider_connections WHERE provider = 'STRAVA' AND provider_user_id = ?",
                this::map, athleteId).stream().findFirst();
    }

    public void save(UUID id, UUID userId, long athleteId, String accessToken, String refreshToken, Instant expiresAt) {
        jdbc.update("""
                INSERT INTO provider_connections
                    (id, user_id, provider, provider_user_id, access_token_ciphertext,
                     refresh_token_ciphertext, token_expires_at)
                VALUES (?, ?, 'STRAVA', ?, ?, ?, ?)
                ON CONFLICT (user_id, provider) DO UPDATE SET
                    provider_user_id = EXCLUDED.provider_user_id,
                    access_token_ciphertext = EXCLUDED.access_token_ciphertext,
                    refresh_token_ciphertext = EXCLUDED.refresh_token_ciphertext,
                    token_expires_at = EXCLUDED.token_expires_at,
                    status = 'CONNECTED', last_error = NULL, updated_at = now()
                """, id, userId, athleteId, accessToken, refreshToken, ts(expiresAt));
    }

    public boolean reserveManualSync(UUID userId, Instant now) {
        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
        // Deliberately no status guard: the 15-minute cooldown already prevents overlapping
        // manual runs, and unlike a `status <> 'SYNCING'` check it recovers by itself when a
        // worker dies mid-sync and leaves the row stuck on SYNCING.
        return jdbc.update("""
                UPDATE provider_connections SET
                    manual_sync_day = ?,
                    manual_sync_count = CASE WHEN manual_sync_day = ? THEN manual_sync_count + 1 ELSE 1 END,
                    last_manual_sync_at = ?, status = 'SYNCING', last_error = NULL, updated_at = now()
                WHERE user_id = ? AND provider = 'STRAVA'
                  AND (last_manual_sync_at IS NULL OR last_manual_sync_at <= ?)
                  AND (manual_sync_day IS DISTINCT FROM ? OR manual_sync_count < 4)
                """, today, today, ts(now), userId, ts(now.minus(StravaConnection.MANUAL_SYNC_COOLDOWN)), today) == 1;
    }

    public void updateTokens(UUID id, String accessToken, String refreshToken, Instant expiresAt) {
        jdbc.update("""
                UPDATE provider_connections SET access_token_ciphertext = ?,
                    refresh_token_ciphertext = ?, token_expires_at = ?, updated_at = now()
                WHERE id = ?
                """, accessToken, refreshToken, ts(expiresAt), id);
    }

    public void completed(UUID id, Instant syncedAt) {
        jdbc.update("UPDATE provider_connections SET status = 'CONNECTED', last_error = NULL, last_synced_at = ?, updated_at = now() WHERE id = ?",
                ts(syncedAt), id);
    }

    public void failed(UUID id, String error) {
        String safe = error == null ? "Sync failed" : error.substring(0, Math.min(500, error.length()));
        jdbc.update("UPDATE provider_connections SET status = 'ERROR', last_error = ?, updated_at = now() WHERE id = ?",
                safe, id);
    }

    public void delete(UUID userId) {
        jdbc.update("DELETE FROM provider_connections WHERE user_id = ? AND provider = 'STRAVA'", userId);
    }

    /**
     * Forgets the webhook events received for one Strava athlete.
     *
     * <p>These rows are keyed by the Strava athlete id, not by our user id, so nothing deletes them
     * on their own — not the connection's removal, not even the cascade that fires when the Koræi
     * account is deleted. Left alone they outlive the account they came from, which is both a
     * retention problem (§7.12) and a breach of the API Agreement's deletion clause.
     *
     * <p>Losing the dedup keys is harmless: they only matter while events for that athlete are
     * still arriving, and by the time this runs the authorization is being revoked.
     */
    public int forgetEvents(long athleteId) {
        return jdbc.update("DELETE FROM provider_events WHERE provider = 'STRAVA' AND provider_user_id = ?",
                athleteId);
    }

    public boolean rememberEvent(String key, long athleteId, long objectId, String type) {
        return jdbc.update("""
                INSERT INTO provider_events
                    (dedup_key, provider, provider_user_id, external_object_id, event_type)
                VALUES (?, 'STRAVA', ?, ?, ?) ON CONFLICT DO NOTHING
                """, key, athleteId, objectId, type) == 1;
    }

    /**
     * Binds an {@link Instant} as a JDBC timestamp.
     *
     * <p>The PostgreSQL driver has no mapping for {@code java.time.Instant}, so handing one to
     * {@code JdbcTemplate} does not bind a timestamp — it reaches the server as a value Postgres
     * cannot coerce into {@code timestamptz}, and the statement is rejected with a SQLSTATE in
     * class 42. Spring reports every class-42 state as {@code BadSqlGrammarException}, so the
     * failure reads as broken SQL and sends you looking at the query, which is correct.
     *
     * <p>Both hand-written JDBC repositories in this project already convert at the call site
     * ({@code ActivityQueryRepository}, {@code UserActivitySummaryRepository}); this one did not,
     * in four places. A named method rather than four inline conversions, so the next query cannot
     * quietly forget it.
     */
    private static Timestamp ts(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private StravaConnection map(ResultSet rs, int row) throws SQLException {
        return new StravaConnection(
                rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getLong("provider_user_id"), rs.getString("access_token_ciphertext"),
                rs.getString("refresh_token_ciphertext"), rs.getTimestamp("token_expires_at").toInstant(),
                instant(rs, "last_synced_at"), rs.getObject("manual_sync_day", LocalDate.class),
                rs.getInt("manual_sync_count"), instant(rs, "last_manual_sync_at"),
                rs.getString("status"), rs.getString("last_error"));
    }

    private Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
