package app.hybrx.controller;

import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSubscription;
import app.hybrx.service.strava.StravaSyncService;
import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public callback required by Strava; it accepts no Hybrx user id. */
@RestController
public class StravaWebhookController {

    private static final org.slf4j.Logger securityLog = org.slf4j.LoggerFactory.getLogger("SECURITY");

    /** Events one source may send in a minute; Strava sends one per workout, retried a few times. */
    static final long PER_SOURCE_PER_MINUTE = 60;
    /** Events one athlete id may carry in a minute, whoever sends them. */
    static final long PER_OWNER_PER_MINUTE = 30;
    /** The ceiling for everybody together; wide, because the two above do the real work. */
    static final long PLATFORM_PER_MINUTE = 3_000;
    /**
     * Wrong subscription ids one source may send in an hour before it is refused outright.
     *
     * <p>Scan S-013: the id was checked before any limit, and 403 for a wrong one against 200 for
     * the right one is an oracle - 1,500 guesses in four seconds, none refused. Past this many
     * wrong ids a source gets 429 for everything for the rest of the hour, right id or wrong,
     * so the answer no longer says which was which. Strava sends the right one, so it never gets
     * here. A distributed guess is still possible; removing Strava (S-021) is what closes it.
     */
    static final long WRONG_IDS_PER_HOUR = 10;

    /** Sources that ran out of wrong ids, refused without looking at the id until the hour is out. */
    private final com.github.benmanes.caffeine.cache.Cache<String, Boolean> guessing =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(10_000)
                    .expireAfterWrite(Duration.ofHours(1))
                    .build();

    private final StravaProperties properties;
    private final StravaSubscription subscription;
    private final StravaSyncService sync;
    private final RateLimiter rateLimiter;
    private final ClientIpResolver ips;

    public StravaWebhookController(
            StravaProperties properties, StravaSubscription subscription,
            StravaSyncService sync, RateLimiter rateLimiter, ClientIpResolver ips) {
        this.properties = properties;
        this.subscription = subscription;
        this.sync = sync;
        this.rateLimiter = rateLimiter;
        this.ips = ips;
    }

    @GetMapping("/webhooks/strava")
    public ResponseEntity<Map<String, String>> verify(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String token,
            @RequestParam("hub.challenge") String challenge,
            HttpServletRequest request) {
        // Limited per source, like the POST: this is a 200/403 oracle on the verify token, and
        // without a ceiling a hand-picked token falls to a dictionary. The comparison is constant
        // time, so timing tells nothing; the count is what has to be bounded. Sixty a minute is
        // sixty times what Strava ever sends. Security audit of September 2026, B-4.
        // Per network, like every stranger here: an exact IPv6 address is a new bucket per request
        // (scan, giro 4; S-152 had reached the POST and not this).
        if (!rateLimiter.tryConsume("webhook:strava:verify:" + ClientIpResolver.networkOf(ips.resolve(request)),
                60, Duration.ofMinutes(1))) {
            return ResponseEntity.status(429).build();
        }
        // The subscription id is not required here, and must not be: this handshake is how the
        // subscription gets created in the first place, and Strava only returns its id afterwards.
        if (!"subscribe".equals(mode) || !properties.verifyTokenMatches(token)) {
            return ResponseEntity.status(403).build();
        }
        return ResponseEntity.ok(Map.of("hub.challenge", challenge));
    }

    @PostMapping("/webhooks/strava")
    public ResponseEntity<Void> event(@RequestBody WebhookEvent event, HttpServletRequest request) {
        // Strava does not sign event bodies. Checking the subscription id is the strongest
        // documented routing check; the worker still fetches authoritative data with the token.
        //
        // Read from StravaSubscription rather than from the configuration, because the id cannot be
        // configured before it exists: a subscription is created against a deployment that is
        // already answering, so the value only becomes known at runtime. Until one is registered
        // this is zero and every event is refused, which is the same safe default as before - the
        // difference is that the application now goes and registers one instead of waiting for
        // somebody to notice.
        // Its network, as for every stranger: one IPv6 subscriber is a whole /64 of addresses.
        String source = ClientIpResolver.networkOf(ips.resolve(request));
        if (guessing.getIfPresent(source) != null) {
            return ResponseEntity.status(429).build();
        }
        if (!subscription.registered() || event.subscriptionId() != subscription.id()) {
            if (!rateLimiter.tryConsume("webhook:strava:wrong-id:" + source, WRONG_IDS_PER_HOUR,
                    Duration.ofHours(1))) {
                guessing.put(source, Boolean.TRUE);
                securityLog.warn("Strava webhook: too many wrong subscription ids from ip={}", source);
                return ResponseEntity.status(429).build();
            }
            return ResponseEntity.status(403).build();
        }
        if (event.ownerId() <= 0 || event.objectId() <= 0
                || event.objectType() == null || event.aspectType() == null) {
            return ResponseEntity.badRequest().build();
        }
        // Abuse control, not authentication, and it comes AFTER the checks above so that a refused
        // request spends nothing. One bucket per source and one per athlete id, so that a burst
        // from one place, or about one person, exhausts only its own; the platform bucket is wide
        // and is the last line. It used to be a single deployment-wide bucket consumed before the
        // subscription check, which let unrelated traffic starve Strava's own notifications
        // (security audit of September 2026, M-5). Non-short-circuit '&', as in the login throttle:
        // every bucket is charged for the attempt.
        boolean allowed = rateLimiter.tryConsume("webhook:strava:ip:" + source,
                        PER_SOURCE_PER_MINUTE, Duration.ofMinutes(1))
                & rateLimiter.tryConsume("webhook:strava:owner:" + event.ownerId(),
                        PER_OWNER_PER_MINUTE, Duration.ofMinutes(1))
                & rateLimiter.tryConsume("webhook:strava", PLATFORM_PER_MINUTE, Duration.ofMinutes(1));
        if (!allowed) {
            // Logged: a throttled webhook otherwise looks, from outside, like a week without workouts.
            securityLog.warn("Strava webhook rate limit hit ip={} ownerId={}", source, event.ownerId());
            return ResponseEntity.status(429).build();
        }
        sync.acceptWebhook(event.ownerId(), event.objectId(), event.objectType(),
                event.aspectType(), event.eventTime(), event.authorizationWithdrawn());
        return ResponseEntity.ok().build();
    }

    /**
     * One push notification.
     *
     * <p>{@code updates} is a free-form map in Strava's payload: for an activity it carries the
     * changed fields, for an athlete it carries {@code authorized: "false"} when the athlete
     * revokes the application from their own Strava settings. Modelled as a map rather than a typed
     * record because its keys differ per event and an unexpected one must not fail deserialization
     * — a rejected payload here would be a revocation we never heard about.
     */
    public record WebhookEvent(
            @JsonProperty("owner_id") long ownerId,
            @JsonProperty("object_id") long objectId,
            @JsonProperty("object_type") String objectType,
            @JsonProperty("aspect_type") String aspectType,
            @JsonProperty("subscription_id") long subscriptionId,
            @JsonProperty("event_time") long eventTime,
            @JsonProperty("updates") Map<String, Object> updates) {

        /**
         * Whether this event says the athlete has withdrawn our access.
         *
         * <p>Strava sends the flag as the *string* "false", not a JSON boolean, which is exactly
         * the sort of detail that turns into a revocation silently ignored. Compared as text, and
         * only "false" counts — anything else is treated as still authorized, because wrongly
         * deleting an athlete's history is the worse mistake of the two.
         */
        public boolean authorizationWithdrawn() {
            return updates != null && "false".equals(String.valueOf(updates.get("authorized")));
        }
    }
}
