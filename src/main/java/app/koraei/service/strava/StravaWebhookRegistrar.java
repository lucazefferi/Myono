package app.koraei.service.strava;

import com.fasterxml.jackson.databind.JsonNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Registers this deployment's callback with Strava, so a workout arrives the moment it is saved.
 *
 * <p>Everything downstream was already built and correct: the public callback, the handshake, the
 * per-event deduplication, the queue, the import, the deletion of a withdrawn authorization. The
 * link that was missing was not code — <b>nobody had told Strava where to push</b>. An athlete
 * finished a run, Strava recorded it, and Koræi heard nothing until the next manual sync.
 *
 * <p>It was missing for a structural reason, not an oversight. A subscription can only be created
 * once the application is deployed and answering its own handshake, so it cannot be part of the
 * environment written before the first deploy — and the id it produces was a required setting that
 * defaulted to zero, which made the callback refuse every event. The feature shipped switched off
 * and looked exactly like a feature that did not work.
 *
 * <p>So the application does it itself, on the one occasion it can: after startup, when it is
 * answering requests.
 *
 * <p><b>Once per boot, and no more.</b> There is no schedule and no polling here — a subscription
 * is not something that drifts, and asking Strava on a timer would be paying for a request to be
 * told what we already know. A restart is also the only moment the answer can have changed for a
 * reason of ours: a new public address is a new deployment, and a new deployment has just booted.
 *
 * <p>What that reconciliation costs is one call to Strava per start, and what it changes is
 * usually nothing: the id is read back from {@code strava_subscription}, confirmed against what
 * Strava reports, and left alone. The stored row only moves on a first registration or on an
 * address that has changed.
 *
 * <ol>
 *   <li>Ask Strava what is already registered. There is at most one subscription per application,
 *       and creating a second is a 400 that reads like a credentials problem.
 *   <li>If one exists for this exact callback, adopt its id and stop. A redeploy is a no-op.
 *   <li>If one exists for a different address — a preview deployment, a domain that has moved —
 *       delete it and register ours. Two deployments cannot both receive; the one that booted last
 *       wins, which is the behaviour that makes moving domains work at all.
 *   <li>Otherwise create it and remember the id.
 * </ol>
 *
 * <p><b>Nothing here throws.</b> Strava being unreachable, or refusing, must not stop the
 * application from starting: manual sync still works, and the only cost is that the athlete presses
 * a button. A failure is logged with what to check and the next boot tries again.
 *
 * <p>Garmin and Apple Health will need the same shape — list, adopt or create, remember — with a
 * different vocabulary. Building it generically now, for one provider, would be inventing an
 * abstraction from a single example.
 */
@Component
public class StravaWebhookRegistrar {

    private static final Logger log = LoggerFactory.getLogger(StravaWebhookRegistrar.class);

    /** The path {@code StravaWebhookController} answers on, and the only one Strava may be given. */
    private static final String CALLBACK_PATH = "/webhooks/strava";

    private final StravaClient client;
    private final StravaProperties properties;
    private final StravaSubscription subscription;
    private final String publicBaseUrl;

    public StravaWebhookRegistrar(
            StravaClient client,
            StravaProperties properties,
            StravaSubscription subscription,
            @Value("${app.public-base-url:}") String publicBaseUrl) {
        this.client = client;
        this.properties = properties;
        this.subscription = subscription;
        this.publicBaseUrl = publicBaseUrl == null ? "" : publicBaseUrl.trim();
    }

    /**
     * After startup, not during it.
     *
     * <p>Strava verifies the callback synchronously while answering the create request: it calls
     * our own handshake and waits for the reply. During context refresh the web server is not yet
     * taking requests, so registering there would deadlock on ourselves and time out.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Order(Integer.MAX_VALUE)
    public void registerOnStartup() {
        if (!properties.enabled() || properties.webhookVerifyToken() == null
                || properties.webhookVerifyToken().isBlank()) {
            return;
        }
        if (publicBaseUrl.isEmpty()) {
            log.info("Strava push notifications are off: set APP_PUBLIC_BASE_URL to the address "
                    + "Strava should call, e.g. https://koraei.example.app");
            return;
        }
        String callback = callbackUrl();
        try {
            adoptOrCreate(callback);
        } catch (RuntimeException failed) {
            // Deliberately swallowed. A provider that will not talk to us is not a reason to refuse
            // to start; manual sync still works and the next boot tries again.
            //
            // And since the id is stored, this is no longer the disaster it was. The subscription
            // we registered last time is read back from the database, so push notifications keep
            // arriving through a Strava outage that happens to coincide with our restart - which
            // used to leave the callback refusing every workout, silently, until the next deploy.
            log.warn("Could not reconcile the Strava push subscription for {}. {} Check that this "
                    + "address is reachable from the internet and that "
                    + "STRAVA_WEBHOOK_VERIFY_TOKEN is set. Cause: {}",
                    callback,
                    subscription.registered()
                            ? "Continuing with stored subscription " + subscription.id() + "."
                            : "Nothing is stored either, so workouts will only arrive on a manual "
                                    + "sync until the next restart.",
                    failed.toString());
        }
    }

    private void adoptOrCreate(String callback) {
        for (JsonNode existing : client.pushSubscriptions()) {
            long id = existing.path("id").asLong(0);
            String url = existing.path("callback_url").asText("");
            if (callback.equals(url)) {
                if (subscription.remember(id, callback)) {
                    log.info("Strava push subscription {} already registered for {}", id, callback);
                }
                return;
            }
            // Registered, but pointing somewhere else: a preview deployment, or a domain that has
            // moved. Strava allows one per application, so the old one has to go before ours can
            // exist. The deployment that booted last wins, which is what makes a move work.
            log.info("Replacing Strava push subscription {}, which points at {}", id, url);
            client.deletePushSubscription(id);
        }

        long created = client.createPushSubscription(callback, properties.webhookVerifyToken());
        if (created > 0) {
            subscription.remember(created, callback);
            log.info("Strava push subscription {} created for {}. Workouts will now arrive as they "
                    + "are recorded.", created, callback);
        } else {
            log.warn("Strava accepted the subscription request for {} but returned no id", callback);
        }
    }

    /** The one address Strava may be given, built from the configured base and a fixed path. */
    private String callbackUrl() {
        String base = publicBaseUrl.endsWith("/")
                ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
                : publicBaseUrl;
        return base + CALLBACK_PATH;
    }
}
