package app.hybrx.controller;

import app.hybrx.dto.HealthReadWindow;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.dto.HealthStepsView;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.HealthReadPlan;
import app.hybrx.service.HealthStepsService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

/** Session + CSRF authentication; a short-lived ticket also prevents cross-account read races. */
@RestController
@RequestMapping("/api/health")
public class HealthSyncController {
    private static final String TICKET = HealthSyncController.class.getName() + ".ticket";
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final HealthStepsService health;
    private final boolean enabled;

    public HealthSyncController(CurrentUserProvider currentUser, CurrentAthlete athlete,
            HealthStepsService health, @Value("${app.health.enabled:false}") boolean enabled) {
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.health = health;
        this.enabled = enabled;
    }

    /** A fresh context invalidates an older tab's read rather than importing into a changed account. */
    @PostMapping("/context")
    public ResponseEntity<?> context(HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var user = currentUser.get();
        var zone = athlete.now().zone();
        var now = Instant.now();
        var ticket = new Ticket(UUID.randomUUID().toString(), user.id(), zone.getId(), now,
                HealthReadPlan.windows(zone, now));
        session.setAttribute(TICKET, ticket);
        return ResponseEntity.ok(Map.of("version", 1, "ticket", ticket.id(),
                "timeZone", ticket.zone(), "windows", ticket.windows()));
    }

    @PostMapping(value = "/steps", consumes = "application/json")
    public ResponseEntity<?> sync(@Valid @RequestBody HealthStepsUpload upload, HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var userId = currentUser.get().id();
        Object stored = session.getAttribute(TICKET);
        if (!(stored instanceof Ticket ticket) || !ticket.userId().equals(userId)
                || !ticket.id().equals(upload.ticket())
                || ticket.issuedAt().plus(Duration.ofMinutes(5)).isBefore(Instant.now())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "STALE_READ"));
        }
        health.save(userId, upload, ticket.zone(), ticket.issuedAt(), ticket.windows());
        // The same ticket may be retried after a lost response; the database upsert is idempotent.
        return ResponseEntity.ok(Map.of("received", upload.days().size()));
    }

    @GetMapping("/steps")
    public ResponseEntity<List<HealthStepsView>> recent() {
        if (!enabled) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(health.recent(currentUser.get().id()));
    }

    /** Erasing imports does not revoke OS permissions. No background job can restore them. */
    @DeleteMapping("/steps")
    public ResponseEntity<Void> delete(HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        session.removeAttribute(TICKET);
        health.delete(currentUser.get().id());
        return ResponseEntity.noContent().build();
    }

    /** Malformed JSON must not reach the generic exception logger with health payload fragments. */
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<?> invalid() {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_HEALTH_DATA"));
    }

    private record Ticket(String id, UUID userId, String zone, Instant issuedAt,
            List<HealthReadWindow> windows) {}
}
