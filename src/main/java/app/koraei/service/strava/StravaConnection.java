package app.koraei.service.strava;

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
}
