package app.koraei.service.strava;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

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
}
