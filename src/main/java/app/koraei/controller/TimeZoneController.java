package app.koraei.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import app.koraei.security.CurrentUserProvider;
import app.koraei.service.AthleteClock;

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

    private final AthleteClock clock;
    private final CurrentUserProvider currentUser;

    public TimeZoneController(AthleteClock clock, CurrentUserProvider currentUser) {
        this.clock = clock;
        this.currentUser = currentUser;
    }

    @PostMapping("/timezone")
    public ResponseEntity<Void> report(@RequestParam("zone") String zone) {
        // Bounded before it reaches the service: a zone id is at most a few dozen characters, and
        // there is no reason to hand a megabyte of request body to a set lookup.
        if (zone != null && zone.length() <= 64) {
            clock.rememberZone(currentUser.get().id(), zone);
        }
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
