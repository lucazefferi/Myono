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
        if (!rateLimiter.tryConsume("webhook:strava:verify:" + ips.resolve(request), 60,
                Duration.ofMinutes(1))) {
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
    public ResponseEntity<Void> event(@RequestBody WebhookEvent event) {
        // This is abuse control, not authentication: Strava publishes no request signature.
        if (!rateLimiter.tryConsume("webhook:strava", 300, Duration.ofMinutes(1))) {
            return ResponseEntity.status(429).build();
        }
        // Strava does not sign event bodies. Checking the subscription id is the strongest
        // documented routing check; the worker still fetches authoritative data with the token.
        //
        // Read from StravaSubscription rather than from the configuration, because the id cannot be
        // configured before it exists: a subscription is created against a deployment that is
        // already answering, so the value only becomes known at runtime. Until one is registered
        // this is zero and every event is refused, which is the same safe default as before - the
        // difference is that the application now goes and registers one instead of waiting for
        // somebody to notice.
        if (!subscription.registered() || event.subscriptionId() != subscription.id()) {
            return ResponseEntity.status(403).build();
        }
        if (event.ownerId() <= 0 || event.objectId() <= 0
                || event.objectType() == null || event.aspectType() == null) {
            return ResponseEntity.badRequest().build();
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
