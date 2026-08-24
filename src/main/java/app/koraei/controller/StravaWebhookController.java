package app.koraei.controller;

import app.koraei.security.StravaWebhookSignatureVerifier;
import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSubscription;
import app.koraei.service.strava.StravaSyncService;
import app.koraei.util.RateLimiter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public callback required by Strava; it accepts no Koræi user id. */
@RestController
public class StravaWebhookController {

    private final StravaProperties properties;
    private final StravaSubscription subscription;
    private final StravaSyncService sync;
    private final RateLimiter rateLimiter;
    private final StravaWebhookSignatureVerifier signatures;
    private final ObjectMapper json;

    public StravaWebhookController(
            StravaProperties properties, StravaSubscription subscription,
            StravaSyncService sync, RateLimiter rateLimiter,
            StravaWebhookSignatureVerifier signatures, ObjectMapper json) {
        this.properties = properties;
        this.subscription = subscription;
        this.sync = sync;
        this.rateLimiter = rateLimiter;
        this.signatures = signatures;
        this.json = json;
    }

    @GetMapping("/webhooks/strava")
    public ResponseEntity<Map<String, String>> verify(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String token,
            @RequestParam("hub.challenge") String challenge) {
        // The subscription id is not required here, and must not be: this handshake is how the
        // subscription gets created in the first place, and Strava only returns its id afterwards.
        if (!"subscribe".equals(mode) || !properties.verifyTokenMatches(token)) {
            return ResponseEntity.status(403).build();
        }
        return ResponseEntity.ok(Map.of("hub.challenge", challenge));
    }

    @PostMapping("/webhooks/strava")
    public ResponseEntity<Void> event(
            @RequestHeader(value = "X-Strava-Signature", required = false) String signature,
            @RequestBody byte[] rawBody) {
        // Cheap abuse control first, before either HMAC work or JSON parsing.
        if (!rateLimiter.tryConsume("webhook:strava", 300, Duration.ofMinutes(1))) {
            return ResponseEntity.status(429).build();
        }

        // Authentication is over the exact bytes Strava sent. Never deserialize and re-serialize
        // before checking the HMAC: JSON whitespace and key ordering are not stable representations.
        // A missing signing secret also fails closed, leaving manual sync available but push events
        // disabled until production is configured correctly.
        if (!signatures.verify(signature, rawBody)) {
            return ResponseEntity.status(403).build();
        }

        final WebhookEvent event;
        try {
            event = json.readValue(rawBody, WebhookEvent.class);
        } catch (JsonProcessingException malformed) {
            return ResponseEntity.badRequest().build();
        }

        // The subscription id remains a useful routing check after cryptographic authentication:
        // it prevents an authentic event for a different subscription being processed here.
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
         * <p>Strava sends the flag as the string "false", not a JSON boolean. Compared as text, and
         * only "false" counts — anything else is treated as still authorized, because wrongly
         * deleting an athlete's history is the worse mistake of the two.
         */
        public boolean authorizationWithdrawn() {
            return updates != null && "false".equals(String.valueOf(updates.get("authorized")));
        }
    }
}
