package app.koraei.controller;

import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSyncService;
import app.koraei.util.RateLimiter;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public callback required by Strava; it accepts no Koræi user id. */
@RestController
public class StravaWebhookController {

    private final StravaProperties properties;
    private final StravaSyncService sync;
    private final RateLimiter rateLimiter;

    public StravaWebhookController(
            StravaProperties properties, StravaSyncService sync, RateLimiter rateLimiter) {
        this.properties = properties;
        this.sync = sync;
        this.rateLimiter = rateLimiter;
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
    public ResponseEntity<Void> event(@RequestBody WebhookEvent event) {
        // This is abuse control, not authentication: Strava publishes no request signature.
        if (!rateLimiter.tryConsume("webhook:strava", 300, Duration.ofMinutes(1))) {
            return ResponseEntity.status(429).build();
        }
        // Strava does not sign event bodies. Checking the subscription id is the strongest
        // documented routing check; the worker still fetches authoritative data with the token.
        // webhookEnabled() covers the unconfigured case: with no subscription registered there is
        // nothing to match against, so every event is refused rather than half-trusted.
        if (!properties.webhookEnabled() || event.subscriptionId() != properties.subscriptionId()) {
            return ResponseEntity.status(403).build();
        }
        if (event.ownerId() <= 0 || event.objectId() <= 0
                || event.objectType() == null || event.aspectType() == null) {
            return ResponseEntity.badRequest().build();
        }
        sync.acceptWebhook(event.ownerId(), event.objectId(), event.objectType(),
                event.aspectType(), event.eventTime());
        return ResponseEntity.ok().build();
    }

    public record WebhookEvent(
            @JsonProperty("owner_id") long ownerId,
            @JsonProperty("object_id") long objectId,
            @JsonProperty("object_type") String objectType,
            @JsonProperty("aspect_type") String aspectType,
            @JsonProperty("subscription_id") long subscriptionId,
            @JsonProperty("event_time") long eventTime) {
    }
}
