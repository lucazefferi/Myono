package app.koraei.service.strava;

import app.koraei.dto.NewActivity;
import app.koraei.dto.StravaConnection;
import app.koraei.event.ActivityImportedEvent;
import app.koraei.repository.ActivityRepository;
import app.koraei.repository.StravaConnectionRepository;
import app.koraei.service.ActivityService;
import app.koraei.service.DashboardService;
import app.koraei.service.TrainingLoadCalculator;
import app.koraei.service.UserService;
import app.koraei.util.IdGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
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
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ApplicationEventPublisher events;
    private final DashboardService dashboard;

    public StravaSyncService(StravaConnectionRepository connections, ActivityRepository activities,
            ActivityService activityService, StravaClient client, TokenCipher cipher, IdGenerator ids,
            @Qualifier("fitImportExecutor") Executor executor, TrainingLoadCalculator trainingLoad,
            UserService users, ApplicationEventPublisher events, DashboardService dashboard) {
        this.connections = connections;
        this.activities = activities;
        this.activityService = activityService;
        this.client = client;
        this.cipher = cipher;
        this.ids = ids;
        this.executor = executor;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.events = events;
        this.dashboard = dashboard;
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
        StravaConnection connection = connections.findForUser(userId).orElse(null);
        if (connection == null) {
            return false; // disconnected between the reservation and here; nothing left to sync
        }
        try {
            executor.execute(() -> syncConnection(connection, null));
        } catch (RejectedExecutionException queueFull) {
            // The reservation set the row to SYNCING; without this the connection would stay
            // there until the cooldown expires, showing a sync that never actually started.
            connections.failed(connection.id(), "Import queue is full");
            return false;
        }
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
        try {
            executor.execute(() -> syncConnection(connection, objectId));
        } catch (RejectedExecutionException queueFull) {
            // Dropping the event is acceptable: the next manual sync re-reads recent activities
            // from the API, so the workout is delayed, not lost.
            log.warn("Import queue full; dropping Strava event {} for connection {}", objectId, connection.id());
        }
    }

    /**
     * Severs the connection and deletes everything that came through it.
     *
     * <p>The athlete loses their imported Strava workouts, not just the link. That is what the API
     * Agreement requires — all data about an end user is deleted once they cancel the application's
     * access — and it is why the button asks for confirmation first, in as many words. Anything
     * uploaded as a {@code .FIT} is untouched: it never came from Strava.
     *
     * <p>Order matters. Revoke first, so that a failure to reach Strava is a warning rather than a
     * half-deleted account; then the data; then the tokens. Local deletion goes ahead even if the
     * revocation call fails, because the alternative is keeping credentials the athlete asked us to
     * destroy.
     */
    @Transactional
    public void disconnect(UUID userId) {
        connections.findForUser(userId).ifPresent(connection -> {
            try {
                client.revoke(validAccessToken(connection));
            } catch (RuntimeException e) {
                log.warn("Strava revocation failed for connection {}; deleting local data anyway",
                        connection.id());
            }
            long removed = activityService.deleteAllFromSource(userId, SOURCE);
            connections.forgetEvents(connection.athleteId());
            connections.delete(userId);
            // The dashboard is cached for fifteen minutes; without this the athlete disconnects,
            // watches the card empty, and goes on seeing the deleted workouts in every figure
            // above it.
            dashboard.invalidate(userId);
            log.info("Strava disconnected for user {}; {} activities deleted", userId, removed);
        });
    }

    private void syncConnection(StravaConnection original, Long activityId) {
        try {
            String token = validAccessToken(original);
            // One profile read per sync, not per activity: the athlete's max HR is the same for
            // every workout in the batch.
            Integer profileMaxHr = users.getProfile(original.userId()).effectiveMaxHr();
            if (activityId == null) {
                Instant after = original.lastSyncedAt() == null
                        ? Instant.now().minus(30, ChronoUnit.DAYS)
                        : original.lastSyncedAt().minus(10, ChronoUnit.MINUTES);
                client.activities(token, after)
                        .forEach(activity -> importActivity(
                                original.userId(), original.athleteId(), profileMaxHr, activity));
            } else {
                importActivity(original.userId(), original.athleteId(), profileMaxHr,
                        client.activity(token, activityId));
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

    private void importActivity(UUID userId, long expectedAthleteId, Integer profileMaxHr, JsonNode json) {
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
                nullableInteger(json, "calories"), computeTrainingLoad(profileMaxHr, json, moving),
                externalId, SOURCE, null);
        try {
            UUID created = activityService.create(userId, activity);
            // The FIT importer publishes this and the Strava importer did not, so a sync inserted
            // workouts the dashboard went on ignoring for up to fifteen minutes: the activity list
            // grew, every figure above it stayed on yesterday's numbers.
            events.publishEvent(new ActivityImportedEvent(userId, created));
        } catch (DataIntegrityViolationException duplicate) {
            log.debug("Strava activity {} was already imported for user {}", externalId, userId);
        }
    }

    /**
     * Same rule as the FIT importer: use the profile's max HR — declared or estimated — and, when
     * the session peaked above that assumption, trust the measurement over the estimate. Without
     * this value the workout would count zero toward readiness and ACWR (spec §9.4).
     */
    private Double computeTrainingLoad(Integer profileMaxHr, JsonNode json, int movingSeconds) {
        Integer sessionMax = nullableInteger(json, "max_heartrate");
        Integer maxHeartRate = profileMaxHr;
        if (maxHeartRate == null || (sessionMax != null && sessionMax > maxHeartRate)) {
            maxHeartRate = sessionMax;
        }
        int duration = movingSeconds > 0 ? movingSeconds : integer(json, "elapsed_time");
        return trainingLoad.calculate(duration, nullableInteger(json, "average_heartrate"), maxHeartRate, null);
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
