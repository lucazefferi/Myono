package app.hybrx.controller;

import java.time.Duration;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteClock;
import app.hybrx.util.RateLimiter;

/**
 * Records which midnight is the athlete's.
 *
 * <p>The alternative was a dropdown of six hundred time zones on the profile page, which nobody
 * fills in and which would have to be got right before the nutrition day could reset correctly. The
 * browser already knows the answer, so it reports it once and the question is never asked.
 *
 * <p>Three things keep this safe despite being a write driven by the client. It takes no user id —
 * the account comes from the security context, so a request can only ever change its own row. The
 * value is validated against the JVM's zone list before anything is stored, so the column cannot
 * hold arbitrary text. And it changes nothing but a display boundary: the worst a malicious value
 * could achieve, if one got through, is the athlete's own day starting at the wrong hour.
 *
 * <p>It answers 204 either way. Whether the zone was already known is of no interest to the browser,
 * and a body would only invite something to depend on it.
 */
@RestController
public class TimeZoneController {

    /**
     * Zone reports an athlete may make an hour. A browser reports once per page at most and only
     * when the zone changed; somebody walking the zones to move their midnight is not a browser
     * (scan S-051).
     */
    static final int PER_HOUR = 20;

    private final AthleteClock clock;
    private final CurrentUserProvider currentUser;
    private final RateLimiter limiter;

    public TimeZoneController(AthleteClock clock, CurrentUserProvider currentUser, RateLimiter limiter) {
        this.clock = clock;
        this.currentUser = currentUser;
        this.limiter = limiter;
    }

    @PostMapping("/timezone")
    public ResponseEntity<Void> report(@RequestParam("zone") String zone) {
        // Bounded before it reaches the service: a zone id is at most a few dozen characters, and
        // there is no reason to hand a megabyte of request body to a set lookup.
        UUID athlete = currentUser.get().id();
        if (zone != null && zone.length() <= 64
                && limiter.tryConsume("timezone:user:" + athlete, PER_HOUR, Duration.ofHours(1))) {
            clock.rememberZone(athlete, zone);
        }
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
