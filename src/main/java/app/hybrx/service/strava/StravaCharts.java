package app.hybrx.service.strava;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import com.fasterxml.jackson.databind.JsonNode;

import app.hybrx.dto.ActivityDetail;
import app.hybrx.dto.StravaConnection;
import app.hybrx.model.Activity;
import app.hybrx.repository.ActivityLapRepository;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;
import app.hybrx.repository.StravaConnectionRepository;
import app.hybrx.repository.StravaEventQueue;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TelemetryIntake;

/**
 * The charts of a Strava workout: its second-by-second streams, asked of Strava and handed to the
 * one door every series comes in by ({@link TelemetryIntake}) - and, since 25/09, the laps of a
 * workout imported before they were read ({@link #askForLaps}, {@link #fetchLaps}), through the same
 * queue.
 *
 * <p>Asked for on 25/09, over a run that had arrived from Strava that morning without charts: <i>«se
 * strava manda dati telemetrici prendili assolutamente»</i>. Until then a Strava import stored the
 * summary alone.
 *
 * <p><b>One more call per workout, on a quota the whole application shares</b> - a hundred reads
 * every fifteen minutes (scan S-021). So it never runs inside a request: it is a row in the queue the
 * webhook already fills, worked by the poller with its batch, its growing wait on a 429 and its
 * retries ({@link StravaEventPoller}). And it is asked only for a workout that has no series yet.
 * Three ways in:
 * <ul>
 *   <li>after an import, for the workout just written ({@link #askAfterImport});</li>
 *   <li>from the poller, which fetches and hands in ({@link #fetch});</li>
 *   <li>from the page of a workout imported before this existed - the morning's run - which asks
 *       once and says the charts are on their way ({@link #askFor}). Asked by the page and not by a
 *       sweep over every Strava workout: a sweep would spend a month of quota on workouts nobody
 *       opens, ahead of the ones just finished.</li>
 * </ul>
 */
@Service
public class StravaCharts {

    private static final Logger log = LoggerFactory.getLogger(StravaCharts.class);

    /** The queue's name for "fetch this workout's streams", beside Strava's own aspect names. */
    static final String STREAMS = "streams";

    /**
     * And for "fetch this workout's laps": for a workout imported before the laps were read (25/09).
     * A new import takes them from the detail it already downloads, with no call of its own.
     */
    static final String LAPS = "laps";

    private static final String SOURCE = "STRAVA";

    /** What the page of a Strava workout without charts can say about them. */
    public enum Asked {
        /** Asked of Strava, or about to be: the page says they are on their way. */
        COMING,
        /** Asked, and Strava had none: a workout typed in on Strava, with nothing recorded. */
        NONE
    }

    private final StravaEventQueue queue;
    private final StravaConnectionRepository connections;
    private final ActivitySourceRepository sources;
    private final ActivityRepository activities;
    private final StravaClient client;
    private final TelemetryIntake intake;
    private final DashboardService dashboard;
    private final ActivityLapRepository laps;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final Clock clock;

    @Autowired
    public StravaCharts(StravaEventQueue queue, StravaConnectionRepository connections,
            ActivitySourceRepository sources, ActivityRepository activities, StravaClient client,
            TelemetryIntake intake, DashboardService dashboard, ActivityLapRepository laps,
            org.springframework.context.ApplicationEventPublisher events) {
        this(queue, connections, sources, activities, client, intake, dashboard, laps, events, Clock.systemUTC());
    }

    StravaCharts(StravaEventQueue queue, StravaConnectionRepository connections,
            ActivitySourceRepository sources, ActivityRepository activities, StravaClient client,
            TelemetryIntake intake, DashboardService dashboard, ActivityLapRepository laps,
            org.springframework.context.ApplicationEventPublisher events, Clock clock) {
        this.queue = queue;
        this.connections = connections;
        this.sources = sources;
        this.activities = activities;
        this.client = client;
        this.intake = intake;
        this.dashboard = dashboard;
        this.laps = laps;
        this.events = events;
        this.clock = clock;
    }

    /**
     * After a workout has been imported from Strava: its streams go in the queue, unless it already
     * has a series - a {@code .FIT} of the same session uploaded first - and the call would be spent
     * for nothing.
     */
    void askAfterImport(UUID userId, long athleteId, long objectId, UUID activityId) {
        if (intake.needsSeries(userId, activityId)) {
            queue.enqueue(key(athleteId, objectId), athleteId, objectId, STREAMS);
        }
    }

    /**
     * From the poller: fetches one workout's streams and hands them in.
     *
     * <p>Nothing is fetched for a workout that is gone or already has its series. A 404 is an answer,
     * not a failure: Strava has no streams for a workout typed in on its site. Anything else - a 429,
     * a token Strava refuses - is thrown for the poller to retry later. The token is asked for only
     * once a call is going to be made, because getting one may itself be a call (a refresh).
     */
    void fetch(StravaConnection connection, Supplier<String> token, long objectId) {
        UUID userId = connection.userId();
        Optional<UUID> found = sources.findActivityId(userId, SOURCE, Long.toString(objectId));
        if (found.isEmpty()) {
            return;
        }
        UUID activityId = found.get();
        if (!intake.needsSeries(userId, activityId)) {
            return;
        }
        Activity workout = activities.findByIdAndUserId(activityId, userId).orElse(null);
        if (workout == null) {
            return;
        }
        JsonNode streams;
        try {
            streams = client.streams(token.get(), objectId);
        } catch (HttpClientErrorException.NotFound none) {
            return;
        }
        TelemetryIntake.Result result = intake.accept(userId, activityId, workout.getStartTime(),
                workout.getDurationSeconds(), StravaStreams.toSamples(workout.getStartTime(), streams));
        if (result.outcome() == TelemetryIntake.Outcome.WRITTEN) {
            // Zones and figures built on the samples are cached for the home; the charts are not
            // (TelemetryIntake forgets them). Not ActivityImportedEvent: the workout was imported
            // already, and its listeners would rewrite the coach's advice for nothing.
            dashboard.invalidate(userId);
        }
        // The workout's own id, never Strava's beside the athlete's: one line would tie the public
        // Strava id to a person (GDPR-11, giro 3).
        log.info("Strava streams for activity {}: {} ({} samples)", activityId, result.outcome(),
                result.written());
    }

    /**
     * From the page of a Strava workout with no charts: asks for them once, and says where they are.
     *
     * <p>Null when there is nothing to ask - not a Strava workout, older than the thirteen months the
     * samples are kept (they would be dropped as soon as written), or no Strava connection any more -
     * and the page says what it says to every workout without charts. A request that failed its
     * attempts is asked again: the athlete opening the page is the moment worth one more try.
     */
    public Asked askFor(UUID userId, ActivityDetail activity) {
        if (!activity.isFromStrava() || !clock.instant().isBefore(activity.detailKeptUntil())) {
            return null;
        }
        StravaConnection connection = connections.findForUser(userId).orElse(null);
        if (connection == null) {
            return null;
        }
        long objectId;
        try {
            objectId = Long.parseLong(activity.externalId());
        } catch (NumberFormatException notAStravaId) {
            return null;
        }
        String key = key(connection.athleteId(), objectId);
        Optional<String> status = queue.statusOf(key);
        if (status.isEmpty()) {
            queue.enqueue(key, connection.athleteId(), objectId, STREAMS);
            return Asked.COMING;
        }
        return switch (status.get()) {
            case "PENDING" -> Asked.COMING;
            case "FAILED" -> {
                queue.rearm(key);
                yield Asked.COMING;
            }
            // DONE, and the page still has no charts: Strava had none to give.
            default -> Asked.NONE;
        };
    }

    /**
     * From the poller: fetches one workout's detail and keeps its laps, for a workout imported
     * before the laps were read. Nothing is fetched for one that is gone or has its laps already; a
     * 404 is an answer (the workout is gone from Strava), anything else is thrown for a retry.
     */
    void fetchLaps(StravaConnection connection, Supplier<String> token, long objectId) {
        UUID userId = connection.userId();
        Optional<UUID> found = sources.findActivityId(userId, SOURCE, Long.toString(objectId));
        if (found.isEmpty() || laps.hasLaps(found.get(), userId)) {
            return;
        }
        JsonNode detail;
        try {
            detail = client.activity(token.get(), objectId);
        } catch (HttpClientErrorException.NotFound gone) {
            return;
        }
        int written = laps.writeIfNone(userId, found.get(), SOURCE, StravaStreams.lapsOf(detail));
        log.info("Strava laps for activity {}: {}", found.get(), written);
        // I giri arrivati dopo l'allenamento: una seduta a blocchi unita a lui li aspetta (WatchLaps, 09/10).
        if (written > 0) {
            events.publishEvent(new app.hybrx.event.ActivityLapsWritten(userId, found.get()));
        }
    }

    /**
     * From the page of a Strava workout without laps: asks for them once, through the queue. A
     * request that failed its attempts is asked again; one that was done and brought none (a workout
     * typed in on Strava) is left alone. The page says nothing about it: the laps are there the next
     * time it opens, or they are not a thing this workout has.
     */
    public void askForLaps(UUID userId, ActivityDetail activity) {
        if (!activity.isFromStrava() || laps.hasLaps(activity.id(), userId)) {
            return;
        }
        StravaConnection connection = connections.findForUser(userId).orElse(null);
        if (connection == null) {
            return;
        }
        long objectId;
        try {
            objectId = Long.parseLong(activity.externalId());
        } catch (NumberFormatException notAStravaId) {
            return;
        }
        String key = key(connection.athleteId(), objectId, LAPS);
        Optional<String> status = queue.statusOf(key);
        if (status.isEmpty()) {
            queue.enqueue(key, connection.athleteId(), objectId, LAPS);
        } else if ("FAILED".equals(status.get())) {
            queue.rearm(key);
        }
    }

    /** One row per workout, however many times it is asked for: the queue deduplicates on this. */
    private static String key(long athleteId, long objectId) {
        return key(athleteId, objectId, STREAMS);
    }

    private static String key(long athleteId, long objectId, String what) {
        return StravaSyncService.sha256(athleteId + ":" + objectId + ":" + what);
    }
}
