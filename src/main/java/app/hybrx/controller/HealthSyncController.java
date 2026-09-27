package app.hybrx.controller;

import app.hybrx.dto.HealthReadWindow;
import app.hybrx.dto.HealthSleepUpload;
import app.hybrx.dto.HealthSleepView;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.dto.HealthStepsView;
import app.hybrx.dto.HealthWorkoutUpload;
import app.hybrx.dto.HealthWorkoutWindow;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.HealthConsentService;
import app.hybrx.service.HealthReadPlan;
import app.hybrx.service.HealthSleepService;
import app.hybrx.service.HealthStepsService;
import app.hybrx.service.HealthWorkoutService;
import app.hybrx.service.NoHealthConsent;
import app.hybrx.service.PhoneImports;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.LinkedHashMap;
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
    private static final Duration TICKET_TTL = Duration.ofMinutes(10);
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final HealthStepsService health;
    private final HealthWorkoutService workouts;
    private final HealthSleepService sleep;
    private final HealthConsentService consent;
    private final PhoneImports phoneImports;
    private final boolean enabled;

    public HealthSyncController(CurrentUserProvider currentUser, CurrentAthlete athlete,
            HealthStepsService health, HealthWorkoutService workouts, HealthSleepService sleep,
            HealthConsentService consent, PhoneImports phoneImports,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.health = health;
        this.workouts = workouts;
        this.sleep = sleep;
        this.consent = consent;
        this.phoneImports = phoneImports;
        this.enabled = enabled;
    }

    /**
     * Drops the read this session had open: after an erasure, a ticket issued before it must not carry
     * an upload in. Here because the ticket's name is this controller's; the erasure from the page
     * ({@code ConnectionsController}) calls it too.
     */
    static void forgetTheRead(HttpSession session) {
        if (session != null) {
            session.removeAttribute(TICKET);
        }
    }

    /**
     * The athlete answered the dialogue that names both readings. Nothing is read by this call.
     *
     * <p>Separate from the uploads because consent is given by the answer, not by the arrival of
     * data: the athlete whose phone returns no workouts agreed to the reading just the same, and
     * before this existed the application had no record of it. It is also what lets the card stop
     * asking — "have they agreed" had been answered with "did anything ever arrive", so an empty
     * phone was asked again at every visit.
     */
    @PostMapping("/consent")
    public ResponseEntity<Void> consent() {
        if (!enabled) return ResponseEntity.notFound().build();
        consent.grantAll(currentUser.get().id(), Instant.now());
        return ResponseEntity.noContent().build();
    }

    /**
     * A fresh context invalidates an older tab's read rather than importing into a changed account.
     *
     * <p>And none without a consent to the text of today (taglio 9, D6): the page that asks may have
     * been drawn before a withdrawal on another device, and the phone is not read on its word. The 409
     * {@code CONSENT} is what the script reads as «ask again».
     */
    @PostMapping("/context")
    public ResponseEntity<?> context(HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var user = currentUser.get();
        if (!consent.mayRead(user.id())) {
            return consentMissing();
        }
        var zone = athlete.now().zone();
        var now = Instant.now();
        var workoutWindow = HealthReadPlan.workoutWindow(now);
        var ticket = new Ticket(UUID.randomUUID().toString(), user.id(), zone.getId(), now,
                HealthReadPlan.windows(zone, now), HealthReadPlan.sleepWindows(zone, now),
                workoutWindow);
        session.setAttribute(TICKET, ticket);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("version", 1);
        response.put("ticket", ticket.id());
        response.put("timeZone", ticket.zone());
        response.put("windows", ticket.windows());
        response.put("sleepWindows", ticket.sleepWindows());
        response.put("workoutWindow", workoutWindow);
        return ResponseEntity.ok(response);
    }

    @PostMapping(value = "/steps", consumes = "application/json")
    public ResponseEntity<?> sync(@Valid @RequestBody HealthStepsUpload upload, HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var userId = currentUser.get().id();
        Object stored = session.getAttribute(TICKET);
        if (!(stored instanceof Ticket ticket) || !ticket.userId().equals(userId)
                || !ticket.id().equals(upload.ticket())
                || ticket.issuedAt().plus(TICKET_TTL).isBefore(Instant.now())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "STALE_READ"));
        }
        health.save(userId, upload, ticket.zone(), ticket.issuedAt(), ticket.windows());
        // The same ticket may be retried after a lost response; the database upsert is idempotent.
        return ResponseEntity.ok(Map.of("received", upload.days().size()));
    }

    /** Le notti, con le finestre del sonno del biglietto: una notte non e' un giorno solare. */
    @PostMapping(value = "/sleep", consumes = "application/json")
    public ResponseEntity<?> syncSleep(@Valid @RequestBody HealthSleepUpload upload,
            HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var userId = currentUser.get().id();
        Object stored = session.getAttribute(TICKET);
        if (!(stored instanceof Ticket ticket) || !ticket.userId().equals(userId)
                || !ticket.id().equals(upload.ticket())
                || ticket.issuedAt().plus(TICKET_TTL).isBefore(Instant.now())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "STALE_READ"));
        }
        sleep.save(userId, upload, ticket.zone(), ticket.issuedAt(), ticket.sleepWindows());
        return ResponseEntity.ok(Map.of("received", upload.nights().size()));
    }

    /**
     * The last fourteen nights, as the contract of {@code docs/prodotto/APP-MOBILE.md} promises. No page asks for
     * them since taglio 9 (27/09): {@code /connections} draws what was read on the server
     * ({@code ConnectionsController}, {@code fragments/health-read}); the route stays for the app (T9-D7).
     */
    @GetMapping("/sleep")
    public ResponseEntity<List<HealthSleepView>> recentSleep() {
        if (!enabled) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(sleep.recent(currentUser.get().id()));
    }

    /** The last fourteen days of steps: the same contract, and no page caller, as {@link #recentSleep()}. */
    @GetMapping("/steps")
    public ResponseEntity<List<HealthStepsView>> recent() {
        if (!enabled) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(health.recent(currentUser.get().id()));
    }

    @PostMapping(value = "/workouts", consumes = "application/json")
    public ResponseEntity<?> syncWorkouts(@Valid @RequestBody HealthWorkoutUpload upload,
            HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var userId = currentUser.get().id();
        Object stored = session.getAttribute(TICKET);
        if (!(stored instanceof Ticket ticket) || !ticket.userId().equals(userId)
                || !ticket.id().equals(upload.ticket()) || ticket.workoutWindow() == null
                || ticket.issuedAt().plus(TICKET_TTL).isBefore(Instant.now())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "STALE_READ"));
        }
        int received = workouts.save(userId, upload, ticket.workoutWindow());
        return ResponseEntity.ok(Map.of("received", received));
    }

    /**
     * Tutto quello che e' arrivato dal telefono, in un colpo solo: passi, notti e allenamenti.
     *
     * <p>Erano due comandi, uno per ambito, e il secondo prendeva il provider dall'URL. Due
     * problemi: *"perche' due bottoni, se tanto la Sync e' una?"* - e il provider lo conosce solo il
     * ponte nativo, quindi da un browser la cancellazione degli allenamenti era irraggiungibile.
     * Una lettura sola merita una cancellazione sola, e la revoca dev'essere raggiungibile da dove
     * si guarda, non da dove si e' letto.
     *
     * <p>Cancellare ritira anche i tre consensi, per primi e nella stessa transazione
     * ({@link PhoneImports#eraseAll}), quindi la prossima lettura torna a chiederli. Non tocca i
     * permessi del sistema operativo, e nessun lavoro in background puo' rimetterli: le letture le
     * chiede l'atleta. Dal taglio 9 (27/09) la pagina non la chiama piu': cancella con un modulo vero
     * ({@code POST /connections/phone/erase}), che funziona anche senza script. Questa resta, perche'
     * e' il contratto di {@code docs/prodotto/APP-MOBILE.md}.
     */
    @DeleteMapping("/imports")
    public ResponseEntity<?> deleteImports(HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        forgetTheRead(session);
        long removed = phoneImports.eraseAll(currentUser.get().id());
        return ResponseEntity.ok(Map.of("removed", removed));
    }

    /**
     * An upload with no consent under it: withdrawn since the page was drawn, or given to the text of
     * before (taglio 9, D6). A 409 like a stale read, because nothing is wrong with the request - but
     * with its own code, which the script reads before anything else: «ask again», not «your session
     * went».
     */
    @ExceptionHandler(NoHealthConsent.class)
    public ResponseEntity<?> noConsent() {
        return consentMissing();
    }

    private static ResponseEntity<?> consentMissing() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "CONSENT"));
    }

    /**
     * The one refusal that is not a malformed request: this account already keeps as much as it may
     * from that phone. Its own status so the page can say something true about it, and not 409,
     * which the script reads as "your session went".
     */
    @ExceptionHandler(HealthWorkoutService.TooManyStored.class)
    public ResponseEntity<?> tooManyStored() {
        return ResponseEntity.unprocessableEntity().body(Map.of("code", "STORED_LIMIT"));
    }

    /**
     * Malformed JSON must not reach the generic exception logger with health payload fragments.
     *
     * <p>{@code MethodArgumentNotValidException} belongs here too, and its absence was a real
     * defect: a body that fails bean validation - a missing consent, a step count that is not an
     * integer, a date outside the window - was caught by the application-wide advice's
     * {@code Exception} handler, which answers with the 500 page and writes a stack trace. A
     * request this endpoint is built to refuse was being reported as a fault of ours, on the one
     * counter that is supposed to mean something is broken.
     */
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class,
            org.springframework.web.bind.MethodArgumentNotValidException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class})
    public ResponseEntity<?> invalid() {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_HEALTH_DATA"));
    }

    private record Ticket(String id, UUID userId, String zone, Instant issuedAt,
            List<HealthReadWindow> windows, List<HealthReadWindow> sleepWindows,
            HealthWorkoutWindow workoutWindow) {}
}
