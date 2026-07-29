package app.koraei.dto;

import java.time.Duration;
import app.koraei.util.RelativeTime;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One athlete's Strava connection, as the repository reads it and the card renders it.
 *
 * <p>It lives in {@code dto} rather than beside the service that uses it because the repository
 * returns it, and a repository that imports from the service package inverts the one dependency
 * direction the architecture tests exist to protect. A plain record crossing both boundaries costs
 * nothing and keeps the arrow pointing one way.
 *
 * <p>The two token fields hold ciphertext, never a usable credential: only {@code TokenCipher} can
 * turn them back into something Strava would accept. That is deliberate — this record reaches the
 * view layer, and a template can render any field it is given.
 */
public record StravaConnection(
        UUID id,
        UUID userId,
        long athleteId,
        String encryptedAccessToken,
        String encryptedRefreshToken,
        Instant expiresAt,
        Instant lastSyncedAt,
        LocalDate manualSyncDay,
        int manualSyncCount,
        Instant lastManualSyncAt,
        String status,
        String lastError) {

    /** How long a manual sync both blocks the next one and is trusted to still be running. */
    public static final Duration MANUAL_SYNC_COOLDOWN = Duration.ofMinutes(15);

    /**
     * Whether a sync is running right now, as far as the UI should believe it.
     *
     * <p>A row SYNCING for longer than the cooldown means the worker died before writing a final
     * state. Reporting that as still running would disable the very button that lets the athlete
     * retry — the reservation query accepts a new sync at exactly the same age — and would keep
     * the card polling forever.
     */
    public boolean syncInProgress() {
        return "SYNCING".equals(status)
                && lastManualSyncAt != null
                && lastManualSyncAt.isAfter(Instant.now().minus(MANUAL_SYNC_COOLDOWN));
    }

    /**
     * How long ago the last synchronisation was, as a message key and its argument.
     *
     * <p>A timestamp answers "when exactly", which is not what somebody checking a connector wants
     * to know - they want to know whether it just ran. Past a week it turns back into a date, because
     * "nine days ago" is vaguer than 29-07-2026 and nobody counts in weeks.
     */
    public RelativeTime.Ago lastSyncedAgo() {
        return RelativeTime.since(lastSyncedAt);
    }
}
