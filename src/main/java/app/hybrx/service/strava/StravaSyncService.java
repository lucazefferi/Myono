package app.hybrx.service.strava;

import app.hybrx.config.ImportExecutorConfig;
import app.hybrx.dto.NewActivity;
import app.hybrx.dto.StravaConnection;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityLapRepository;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.StravaConnectionRepository;
import app.hybrx.repository.StravaEventQueue;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TrainingLoadCalculator;
import app.hybrx.service.UserService;
import app.hybrx.util.IdGenerator;
import tools.jackson.databind.JsonNode;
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
import org.springframework.transaction.support.TransactionTemplate;

/** Coordinates OAuth persistence and background imports without exposing provider tokens. */
@Service
public class StravaSyncService {

    private static final Logger log = LoggerFactory.getLogger(StravaSyncService.class);
    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    /** The queue's name for a revocation, beside Strava's own aspect names for activities. */
    static final String DEAUTHORIZE = "deauthorize";
    private static final String SOURCE = "STRAVA";

    private final StravaConnectionRepository connections;
    private final StravaEventQueue queue;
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
    private final TransactionTemplate transactions;
    private final StravaCharts charts;
    private final ActivityLapRepository laps;

    public StravaSyncService(StravaConnectionRepository connections, StravaEventQueue queue,
            ActivityRepository activities,
            ActivityService activityService, StravaClient client, TokenCipher cipher, IdGenerator ids,
            @Qualifier(ImportExecutorConfig.STRAVA_SYNC_EXECUTOR_BEAN) Executor executor,
            TrainingLoadCalculator trainingLoad,
            UserService users, ApplicationEventPublisher events, DashboardService dashboard,
            TransactionTemplate transactions, StravaCharts charts, ActivityLapRepository laps) {
        this.connections = connections;
        this.queue = queue;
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
        this.transactions = transactions;
        this.charts = charts;
        this.laps = laps;
    }

    public StravaConnection connection(UUID userId) {
        return connections.findForUser(userId).orElse(null);
    }

    /**
     * Exchanges the consent code with Strava and stores the connection.
     *
     * <p>Not {@code @Transactional}, on purpose (scan S-245): the transaction took a pool connection at
     * the start and held it through the HTTP exchange - up to 3 s to connect and 10 to read - so ten
     * athletes connecting while Strava was slow held every place in the pool. The call happens outside;
     * the write is one {@code INSERT … ON CONFLICT} statement and carries its own (the shape of S-038).
     */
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
            connections.failed(connection.id(), "Sync queue is full");
            return false;
        }
        return true;
    }

    /**
     * Handles one push notification from Strava.
     *
     * <p>Four kinds matter, and they are not interchangeable:
     *
     * <ul>
     *   <li><b>activity/create</b> — import the new workout.
     *   <li><b>activity/update</b> — the athlete changed something on Strava (sport type, times,
     *       privacy). Re-read it and replace our copy, because a stale copy is a wrong copy.
     *   <li><b>activity/delete</b> — remove our copy. The API Agreement gives 48 hours, and there
     *       is no second chance at this: no later sync would ever discover the deletion, because a
     *       deleted activity simply stops appearing in a list we already read.
     *   <li><b>athlete/update with authorized=false</b> — the athlete revoked us from Strava's own
     *       settings. That is the same intent as pressing Disconnect here, so it does the same
     *       thing, minus the revocation call that has already happened.
     * </ul>
     *
     * <p>Note which of these touch the network. Creating and updating need a fetch, so they are
     * <b>written to the queue and imported by {@link StravaEventPoller}</b>, not done here: this
     * method runs inside Strava's own HTTP request, and everything it does is time Strava spends
     * waiting for a 200. Deleting and deauthorizing are local statements against our own database,
     * so they run inline — they cost two queries, and the API Agreement gives 48 hours for a
     * deletion, which is not something to make depend on a queue draining.
     *
     * <p>This used to hand the fetch to an in-memory executor. Two threads and a queue of eight is
     * ten events in flight; the eleventh was rejected and <em>dropped</em> — after its deduplication
     * key had been written, so Strava's own retry was then recognised as a duplicate and thrown
     * away too. A hundred athletes finishing at the same time lost about ninety workouts, silently.
     * The queue that replaces it is a table: full means longer, not lost.
     */
    public void acceptWebhook(long athleteId, long objectId, String objectType, String aspectType,
            long eventTime, boolean authorizationWithdrawn) {
        // The callback is public and Strava does not sign event bodies. Resolve the OAuth owner
        // before persisting anything, so invented owner ids cannot fill provider_events.
        StravaConnection connection = connections.findByAthleteId(athleteId).orElse(null);
        if (connection == null) {
            return;
        }
        // Nothing destructive runs in here any more. A deletion or a revocation is queued like an
        // update, and the poller confirms it against Strava's API before acting: the body of an
        // unsigned request is a hint, and the API answer is the authority (security audit of
        // September 2026, A-1). The 48 hours the API Agreement allows for a deletion are far more
        // than the queue needs.
        if ("athlete".equals(objectType)) {
            if (authorizationWithdrawn) {
                String key = sha256(athleteId + ":" + DEAUTHORIZE + ":" + eventTime);
                queue.enqueue(key, athleteId, athleteId, DEAUTHORIZE);
            }
            return;
        }
        if (!"activity".equals(objectType)) {
            return;
        }
        String key = sha256(athleteId + ":" + objectId + ":" + aspectType + ":" + eventTime);
        if ("delete".equals(aspectType)) {
            queue.enqueue(key, athleteId, objectId, aspectType);
            return;
        }
        if (!"create".equals(aspectType) && !"update".equals(aspectType)) {
            return;
        }
        // In coda, e basta: la lettura da Strava la fa il poller. Se la chiave c'e' gia' questo e'
        // un rinvio dello stesso evento, e non va accodato due volte.
        if (queue.enqueue(key, athleteId, objectId, aspectType)) {
            log.debug("Queued Strava {} event {} for connection {}",
                    aspectType, objectId, connection.id());
        }
    }

    /**
     * Imports one queued event. Called by the poller, outside Strava's request.
     *
     * <p>An update replaces rather than patches: dropping our row and re-reading is simpler than
     * field-by-field merging, and correct for every figure Strava computes. <b>It is not free, and
     * this javadoc used to say it was</b> ("nothing of the athlete's own is attached to a Strava
     * activity"): since V119 the athlete's effective time lives on the row, and the laps and the
     * charts hang on it. An activity that only Strava observed is deleted with all of them and comes
     * back with a new id - an open page answers 404 - and renaming it on Strava is enough. Found
     * reading the code on 26/09 (cut 5), not changed here: in DA-FARE §23, at the top of the cut's list.
     *
     * @throws IllegalStateException when the connection is gone, so the poller can settle the row
     *     rather than retry an import that can never succeed
     */
    public void importQueued(long athleteId, long objectId, String aspectType) {
        StravaConnection connection = connections.findByAthleteId(athleteId)
                .orElseThrow(() -> new IllegalStateException("no Strava connection for this athlete"));
        if (DEAUTHORIZE.equals(aspectType)) {
            forgetIfRevoked(connection);
            return;
        }
        if (StravaCharts.STREAMS.equals(aspectType)) {
            // The token only if a call is going to be made: getting one may be a call itself.
            charts.fetch(connection, () -> validAccessToken(connection), objectId);
            return;
        }
        if (StravaCharts.LAPS.equals(aspectType)) {
            charts.fetchLaps(connection, () -> validAccessToken(connection), objectId);
            return;
        }
        if ("delete".equals(aspectType)) {
            deleteIfGoneOnStrava(connection, objectId);
            return;
        }
        if ("update".equals(aspectType)) {
            deleteImported(connection.userId(), objectId);
        }
        syncConnection(connection, objectId);
    }

    /**
     * Deletes our copy only once Strava confirms the activity is gone.
     *
     * <p>The authoritative read is the activity itself, with the athlete's own token: a 404 means
     * the deletion is real; an answer that still carries the activity means the event did not
     * come from Strava, and nothing is touched. Anything else is a transient failure the poller
     * retries.
     */
    private void deleteIfGoneOnStrava(StravaConnection connection, long activityId) {
        try {
            client.activity(validAccessToken(connection), activityId);
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound gone) {
            deleteImported(connection.userId(), activityId);
            return;
        }
        securityLog.warn("Strava delete event not confirmed by the API, ignored athleteId={} activityId={}",
                connection.athleteId(), activityId);
    }

    /**
     * Forgets the athlete only once Strava confirms the authorisation is gone.
     *
     * <p>A revoked grant answers the token refresh or any authenticated call with 401; a grant that
     * still works means the event did not come from Strava, and nothing is deleted.
     */
    private void forgetIfRevoked(StravaConnection connection) {
        try {
            client.activities(validAccessToken(connection), Instant.now());
        } catch (org.springframework.web.client.HttpClientErrorException.Unauthorized
                 | org.springframework.web.client.HttpClientErrorException.Forbidden revoked) {
            forget(connection, "authorization withdrawn on Strava");
            return;
        } catch (org.springframework.web.client.HttpClientErrorException.BadRequest refusedRefresh) {
            // A refresh with a revoked grant is answered 400 by Strava's token endpoint.
            forget(connection, "authorization withdrawn on Strava");
            return;
        }
        securityLog.warn("Strava deauthorization event not confirmed by the API, ignored athleteId={}",
                connection.athleteId());
    }

    /**
     * Removes our copy of one Strava activity.
     *
     * <p>Deliberately silent when there is nothing to delete: Strava sends deletions for workouts
     * we may never have imported — created and removed between two syncs, or older than the window
     * we read — and that is a no-op, not a failure.
     */
    private void deleteImported(UUID userId, long stravaActivityId) {
        boolean removed = activityService.deleteFromSource(userId, SOURCE, Long.toString(stravaActivityId));
        if (removed) {
            dashboard.invalidate(userId);
            log.info("Deleted Strava activity {} for user {} after a webhook event", stravaActivityId, userId);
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
    public void disconnect(UUID userId) {
        connections.findForUser(userId).ifPresent(connection -> {
            revoke(connection);
            forget(connection, "disconnected by the athlete");
        });
    }

    /**
     * The connection an account deletion has to take care of, read while it is still there.
     *
     * <p>The deletion does the Disconnect button's work in two halves, and not in its order (verifiche del
     * taglio 9, 27/09): the receipts inside its transaction ({@link #forgetReceiptsOf}), the connection and
     * the workouts by the cascade from {@code users}, and the call to Strava after the commit
     * ({@link #revoke}) - so an account that is not deleted in the end stays connected, and one that is has
     * nothing left to be half-deleted.
     */
    public java.util.Optional<StravaConnection> connectionOf(UUID userId) {
        return connections.findForUser(userId);
    }

    /**
     * Forgets the event receipts keyed on the athlete's Strava id: rows no cascade reaches, because they
     * carry Strava's id and not ours (security audit of September 2026, M-3). In the caller's transaction.
     */
    public void forgetReceiptsOf(StravaConnection connection) {
        connections.forgetEvents(connection.athleteId());
    }

    /**
     * Asks Strava to withdraw our authorisation, tolerating a Strava that does not answer: the local data
     * goes anyway, because the alternative is keeping credentials the athlete asked us to destroy.
     *
     * <p>Outside any transaction on purpose: this is a call across the internet, and holding a database
     * connection open for its duration is how a slow provider becomes our outage. After an account
     * deletion the connection's row is already gone, and a token refreshed here updates nothing.
     */
    public void revoke(StravaConnection connection) {
        try {
            client.revoke(validAccessToken(connection));
        } catch (RuntimeException e) {
            log.warn("Strava revocation failed for connection {}; deleting local data anyway",
                    connection.id());
        }
    }

    /**
     * Erases everything this connection brought in.
     *
     * <p>Shared by the Disconnect button and by Strava's deauthorization webhook, because the two
     * are the same decision made in two places — and having one of them delete less than the other
     * would be a difference nobody could justify to an auditor or to the athlete.
     *
     * <p>No revocation call here: the button makes it first, and the webhook arrives precisely
     * because it already happened on Strava's side.
     *
     * <p>The transaction is opened with {@code TransactionTemplate} rather than declared with
     * {@code @Transactional}. Both callers are methods of this same class, and a self-invocation
     * never passes through the Spring proxy — the annotation would have been decoration, and the
     * three deletes would each have auto-committed on their own. A failure halfway would then leave
     * an athlete with their workouts gone and the connection still listed, which is the one outcome
     * worse than either doing all of it or none of it.
     */
    private void forget(StravaConnection connection, String reason) {
        UUID userId = connection.userId();
        long removed = transactions.execute(status -> {
            long deleted = activityService.deleteAllFromSource(userId, SOURCE);
            connections.forgetEvents(connection.athleteId());
            connections.delete(userId);
            return deleted;
        });
        // After the commit, not inside it: a cache cleared for a transaction that then rolls back
        // is a cache repopulated from data that still exists.
        dashboard.invalidate(userId);
        log.info("Strava connection {} removed for user {} ({}); {} activities deleted",
                connection.id(), userId, reason, removed);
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
        // authority: never attach another athlete's public activity to this Hybrx account.
        if (json.path("athlete").path("id").asLong(0L) != expectedAthleteId) {
            throw new IllegalStateException("Strava activity owner does not match the OAuth connection");
        }
        String externalId = Long.toString(json.path("id").asLong(0L));
        // Already here under its own row: the first check. Folded into a row written by another
        // source - a gym session finished in the application, then synced from here - is found by
        // the common write through its observation in activity_sources; the second check is only
        // for rows merged before V88, whose Strava id sits in merged_external_id (giro 5).
        if ("0".equals(externalId)
                || activities.existsByUserIdAndSourceAndExternalId(userId, SOURCE, externalId)
                || activities.existsByUserIdAndMergedExternalId(userId, externalId)) {
            return;
        }
        int moving = integer(json, "moving_time");
        double distance = json.path("distance").asDouble(0);
        Double pace = distance > 0 && moving > 0 ? moving / (distance / 1000d) : null;
        NewActivity activity = new NewActivity(
                Instant.parse(json.path("start_date").asString("")),
                // Strava's own vocabulary ("Run", "WeightTraining", "VirtualRide") is not ours, and
                // storing it verbatim printed the raw message key on the athlete's screen.
                SportType.normalize(json.path("sport_type").asString("")).id(),
                integer(json, "elapsed_time"), moving, positiveDouble(json, "distance"),
                nullableInteger(json, "average_heartrate"), nullableInteger(json, "max_heartrate"), pace,
                nullableInteger(json, "average_watts"), nullableInteger(json, "max_watts"),
                nullableInteger(json, "average_cadence"), nullableDouble(json, "total_elevation_gain"),
                nullableInteger(json, "calories"), computeTrainingLoad(profileMaxHr, json, moving),
                externalId, SOURCE);
        try {
            UUID created = activityService.create(userId, activity);
            // The FIT importer publishes this and the Strava importer did not, so a sync inserted
            // workouts the dashboard went on ignoring for up to fifteen minutes: the activity list
            // grew, every figure above it stayed on yesterday's numbers.
            events.publishEvent(new ActivityImportedEvent(userId, created));
            // And its charts: Strava's streams, queued for the poller (StravaCharts).
            charts.askAfterImport(userId, expectedAthleteId, json.path("id").asLong(0L), created);
            // And its laps, which are in the detail already here: no call of their own (25/09).
            // Dopo l'evento dell'allenamento: chi li aspetta per una seduta a blocchi (WatchLaps) lo sa da qui.
            if (laps.writeIfNone(userId, created, SOURCE, StravaStreams.lapsOf(json)) > 0) {
                events.publishEvent(new app.hybrx.event.ActivityLapsWritten(userId, created));
            }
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
        return json.hasNonNull(field) ? (int) Math.round(json.get(field).asDouble(0.0)) : null;
    }

    /**
     * A measurement, or nothing — never a zero standing in for "not measured".
     *
     * <p>Strava reports {@code "distance": 0.0} for a gym session, which is not a distance of zero
     * kilometres, it is the absence of one. Stored as 0 it showed on the dashboard as "0,00 km"
     * next to every set of weights, and it would drag any average that ever counts these rows.
     * That is the rule the project already set for the FIT importer, recorded in DECISIONI.md:
     * missing metrics are NULL, never 0.
     */
    private Double positiveDouble(JsonNode json, String field) {
        Double value = nullableDouble(json, field);
        return value == null || value <= 0 ? null : value;
    }

    private Double nullableDouble(JsonNode json, String field) {
        return json.hasNonNull(field) ? json.get(field).asDouble(0.0) : null;
    }

    /** The queue's deduplication keys: sixty-four characters whatever goes in. */
    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
