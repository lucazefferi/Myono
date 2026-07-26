package app.koraei.service.strava;

import app.koraei.dto.NewActivity;
import app.koraei.repository.ActivityRepository;
import app.koraei.repository.StravaConnectionRepository;
import app.koraei.service.ActivityService;
import app.koraei.util.IdGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates OAuth persistence and background imports without exposing provider tokens. */
@Service
public class StravaSyncService {

    private static final Logger log = LoggerFactory.getLogger(StravaSyncService.class);
    private static final String SOURCE = "STRAVA";

    private final StravaConnectionRepository connections;
    private final ActivityRepository activities;
    private final ActivityService activityService;
    private final StravaClient client;
    private final TokenCipher cipher;
    private final IdGenerator ids;
    private final Executor executor;

    public StravaSyncService(StravaConnectionRepository connections, ActivityRepository activities,
            ActivityService activityService, StravaClient client, TokenCipher cipher, IdGenerator ids,
            @Qualifier("fitImportExecutor") Executor executor) {
        this.connections = connections;
        this.activities = activities;
        this.activityService = activityService;
        this.client = client;
        this.cipher = cipher;
        this.ids = ids;
        this.executor = executor;
    }

    public boolean connected(UUID userId) {
        return connections.findForUser(userId).isPresent();
    }

    public StravaConnection connection(UUID userId) {
        return connections.findForUser(userId).orElse(null);
    }

    @Transactional
    public void connect(UUID userId, String code) {
        StravaClient.Tokens tokens = client.exchange(code);
        if (tokens.athleteId() <= 0) {
            throw new IllegalStateException("Strava did not identify the athlete");
        }
        connections.save(ids.newId(), userId, tokens.athleteId(), cipher.encrypt(tokens.accessToken()),
                cipher.encrypt(tokens.refreshToken()), tokens.expiresAt());
    }

    public boolean requestManualSync(UUID userId) {
        Instant now = Instant.now();
        if (!connections.reserveManualSync(userId, now)) {
            return false;
        }
        executor.execute(() -> syncConnection(connections.findForUser(userId).orElseThrow(), null));
        return true;
    }

    public void acceptWebhook(long athleteId, long objectId, String objectType, String aspectType, long eventTime) {
        if (!"activity".equals(objectType) || !"create".equals(aspectType)) {
            return; // MVP imports new workouts; reconciliation handles anything missed.
        }
        // The callback is public and Strava does not sign event bodies. Resolve the OAuth owner
        // before persisting anything, so invented owner ids cannot fill provider_events.
        StravaConnection connection = connections.findByAthleteId(athleteId).orElse(null);
        if (connection == null) {
            return;
        }
        String key = sha256(athleteId + ":" + objectId + ":" + aspectType + ":" + eventTime);
        if (!connections.rememberEvent(key, athleteId, objectId, aspectType)) {
            return;
        }
        executor.execute(() -> syncConnection(connection, objectId));
    }

    public void disconnect(UUID userId) {
        connections.findForUser(userId).ifPresent(connection -> {
            try {
                client.revoke(validAccessToken(connection));
            } catch (RuntimeException e) {
                log.warn("Strava revocation failed for connection {}; deleting local tokens", connection.id());
            }
            connections.delete(userId);
        });
    }

    private void syncConnection(StravaConnection original, Long activityId) {
        try {
            String token = validAccessToken(original);
            if (activityId == null) {
                Instant after = original.lastSyncedAt() == null
                        ? Instant.now().minus(30, ChronoUnit.DAYS)
                        : original.lastSyncedAt().minus(10, ChronoUnit.MINUTES);
                client.activities(token, after)
                        .forEach(activity -> importActivity(original.userId(), original.athleteId(), activity));
            } else {
                importActivity(original.userId(), original.athleteId(), client.activity(token, activityId));
            }
            connections.completed(original.id(), Instant.now());
        } catch (RuntimeException e) {
            connections.failed(original.id(), "Strava sync failed");
            log.error("Strava sync failed for connection {}", original.id(), e);
        }
    }

    private String validAccessToken(StravaConnection connection) {
        if (connection.expiresAt().isAfter(Instant.now().plusSeconds(60))) {
            return cipher.decrypt(connection.encryptedAccessToken());
        }
        StravaClient.Tokens refreshed = client.refresh(cipher.decrypt(connection.encryptedRefreshToken()));
        connections.updateTokens(connection.id(), cipher.encrypt(refreshed.accessToken()),
                cipher.encrypt(refreshed.refreshToken()), refreshed.expiresAt());
        return refreshed.accessToken();
    }

    private void importActivity(UUID userId, long expectedAthleteId, JsonNode json) {
        // object_id comes from an unsigned public request. The authenticated API response is the
        // authority: never attach another athlete's public activity to this Koræi account.
        if (json.path("athlete").path("id").asLong() != expectedAthleteId) {
            throw new IllegalStateException("Strava activity owner does not match the OAuth connection");
        }
        String externalId = Long.toString(json.path("id").asLong());
        if ("0".equals(externalId) || activities.existsByUserIdAndSourceAndExternalId(userId, SOURCE, externalId)) {
            return;
        }
        int moving = integer(json, "moving_time");
        double distance = json.path("distance").asDouble(0);
        Double pace = distance > 0 && moving > 0 ? moving / (distance / 1000d) : null;
        NewActivity activity = new NewActivity(
                Instant.parse(json.path("start_date").asText()), json.path("sport_type").asText("Workout"),
                integer(json, "elapsed_time"), moving, nullableDouble(json, "distance"),
                nullableInteger(json, "average_heartrate"), nullableInteger(json, "max_heartrate"), pace,
                nullableInteger(json, "average_watts"), nullableInteger(json, "max_watts"),
                nullableInteger(json, "average_cadence"), nullableDouble(json, "total_elevation_gain"),
                nullableInteger(json, "calories"), null, externalId, SOURCE, null);
        try {
            activityService.create(userId, activity);
        } catch (DataIntegrityViolationException duplicate) {
            log.debug("Strava activity {} was already imported for user {}", externalId, userId);
        }
    }

    private int integer(JsonNode json, String field) {
        return json.path(field).asInt(0);
    }

    private Integer nullableInteger(JsonNode json, String field) {
        return json.hasNonNull(field) ? (int) Math.round(json.get(field).asDouble()) : null;
    }

    private Double nullableDouble(JsonNode json, String field) {
        return json.hasNonNull(field) ? json.get(field).asDouble() : null;
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
