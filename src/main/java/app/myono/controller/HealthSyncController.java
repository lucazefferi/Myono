package app.myono.controller;

import app.myono.dto.HealthHeartUpload;
import app.myono.dto.HealthReadWindow;
import app.myono.dto.HealthSeriesUpload;
import app.myono.dto.HealthSleepUpload;
import app.myono.dto.HealthStepsUpload;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.security.CurrentUserProvider;
import app.myono.service.HealthConsentService;
import app.myono.service.HealthHeartService;
import app.myono.service.HealthReadPlan;
import app.myono.service.HealthSeriesService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.HealthWorkoutService;
import app.myono.service.NoHealthConsent;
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
    /** Where each workout whose series was asked for landed, in this read (13/12): see {@link HealthSeriesService#wanted}. */
    private static final String LANDED = HealthSyncController.class.getName() + ".landed";
    /** A read asks a few series per batch: this bounds what the session keeps whatever the phone sends. */
    private static final int MOST_LANDED_KEPT = 30;
    private static final Duration TICKET_TTL = Duration.ofMinutes(10);
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final HealthStepsService health;
    private final HealthWorkoutService workouts;
    private final HealthSleepService sleep;
    private final HealthConsentService consent;
    private final boolean enabled;
    /** L'anello toglie la notte corta e i passi molto sopra il solito (29/10): arrivati, si ricalcola subito. */
    private final app.myono.service.DashboardService dashboard;
    /**
     * I passi e il sonno arrivati sono un tocco (01/12): il mattino del 01/12 il consiglio in testa della Home si è riscritto
     * quattro volte in sette minuti, una per il check-up e tre perché il sonno, i passi e il battito arrivavano uno alla volta
     * e ognuno cambiava i fatti del riquadro. Con un tocco a ogni caricamento, quelli che arrivano a pochi minuti l'uno
     * dall'altro diventano una riscrittura sola, {@link app.myono.service.AthleteTouches#QUIET} dopo l'ultimo; il primo
     * consiglio della giornata si scrive comunque subito, perché la Home aspetta solo quando ha già un consiglio di oggi da
     * mostrare ({@code DashboardCommentController}). Solo il primo arrivo del giorno di ogni fonte, non ogni caricamento
     * ({@link app.myono.service.AthleteTouches#dataArrived}, revisione del 01/12): con la Home aperta il telefono rilegge ogni
     * cinque minuti, e un tocco a ogni lettura teneva l'attesa accesa per sempre.
     */
    private final app.myono.service.AthleteTouches touches;
    /** Il battito secondo per secondo degli allenamenti del telefono (05/12): quali lo aspettano, e il suo arrivo. */
    private final HealthSeriesService series;
    /** Resting heart rate and HRV of each day (09/12). */
    private final HealthHeartService heart;

    public HealthSyncController(CurrentUserProvider currentUser, CurrentAthlete athlete,
            HealthStepsService health, HealthWorkoutService workouts, HealthSleepService sleep,
            HealthConsentService consent,
            @Value("${app.health.enabled:false}") boolean enabled, app.myono.service.DashboardService dashboard,
            app.myono.service.AthleteTouches touches, HealthSeriesService series, HealthHeartService heart) {
        this.heart = heart;
        this.series = series;
        this.dashboard = dashboard;
        this.touches = touches;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.health = health;
        this.workouts = workouts;
        this.sleep = sleep;
        this.consent = consent;
        this.enabled = enabled;
    }

    /**
     * Drops the read this session had open: after an erasure, a ticket issued before it must not carry
     * an upload in. Here because the ticket's name is this controller's; the erasure is the page's
     * ({@code ConnectionsController}).
     */
    static void forgetTheRead(HttpSession session) {
        if (session != null) {
            session.removeAttribute(TICKET);
        }
    }

    /**
     * A fresh context invalidates an older tab's read rather than importing into a changed account.
     *
     * <p>And none without a consent to the text of today (taglio 9, D6): the page that asks may have
     * been drawn before a withdrawal on another device, and the phone is not read on its word. The 409
     * {@code CONSENT} is what the script reads as «give your consent in "I tuoi consensi"».
     *
     * <p>With one consent per reading (25/10) the answer also says which readings this read takes ({@code reads}: the ids
     * agreed to and switched on, {@link HealthConsentService#readable}), and the script asks the phone for those only. Each
     * upload checks its own consent anyway ({@code readUnderConsent}): this list saves the phone the question.
     */
    @PostMapping("/context")
    public ResponseEntity<?> context(HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var user = currentUser.get();
        var readable = consent.readable(user.id());
        if (readable.isEmpty()) {
            return consentMissing();
        }
        var zone = athlete.now().zone();
        var now = Instant.now();
        var workoutWindow = HealthReadPlan.workoutWindow(now);
        var ticket = new Ticket(UUID.randomUUID().toString(), user.id(), zone.getId(), now,
                HealthReadPlan.windows(zone, now), HealthReadPlan.sleepWindows(zone, now),
                workoutWindow);
        session.setAttribute(TICKET, ticket);
        session.removeAttribute(LANDED);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("version", 1);
        response.put("ticket", ticket.id());
        response.put("timeZone", ticket.zone());
        response.put("windows", ticket.windows());
        response.put("sleepWindows", ticket.sleepWindows());
        response.put("workoutWindow", workoutWindow);
        response.put("reads", readable.stream().map(app.myono.model.PhoneRead::id).toList());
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
        dashboard.invalidate(userId);
        touches.dataArrived(userId, "steps", athlete.now().today(), Instant.now());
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
        dashboard.invalidate(userId);
        touches.dataArrived(userId, "sleep", athlete.now().today(), Instant.now());
        return ResponseEntity.ok(Map.of("received", upload.nights().size()));
    }

    /**
     * Resting heart rate and HRV of each day (09/12), on the ticket's calendar days like the steps. Not a touch: the home
     * boxes read them in their next moment, the arrival alone does not rewrite them.
     */
    @PostMapping(value = "/heart", consumes = "application/json")
    public ResponseEntity<?> syncHeart(@Valid @RequestBody HealthHeartUpload upload, HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var userId = currentUser.get().id();
        Object stored = session.getAttribute(TICKET);
        if (!(stored instanceof Ticket ticket) || !ticket.userId().equals(userId)
                || !ticket.id().equals(upload.ticket())
                || ticket.issuedAt().plus(TICKET_TTL).isBefore(Instant.now())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "STALE_READ"));
        }
        heart.save(userId, upload, ticket.zone(), ticket.issuedAt(), ticket.windows());
        return ResponseEntity.ok(Map.of("received", upload.days().size()));
    }

    /**
     * Gli allenamenti, che non sono un tocco (01/12): un allenamento arrivato è quello che il consiglio deve dire, e non
     * aspetta il suo stesso caricamento. Se nella stessa lettura sono arrivati anche i passi o il sonno, il loro tocco lo fa
     * aspettare lo stesso, al più {@link app.myono.service.AthleteTouches#QUIET}: si accetta, perché la lettura del telefono
     * manda i suoi pezzi uno dopo l'altro, e riscriverlo subito vorrebbe dire riscriverlo di nuovo al pezzo dopo.
     */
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
        var saved = workouts.save(userId, upload, ticket.workoutWindow());
        int received = saved.received();
        // Quali di questi aspettano la serie (05/12): il telefono la legge e la manda a /series, uno alla volta. Un'app
        // di prima legge solo «received», e il campo in piu' non la tocca. Niente, se la lettura e' spenta. Dove sono
        // arrivati resta nella sessione per /series (13/12): una seconda app del telefono non ha un'osservazione sua.
        List<String> wanted = received > 0 ? series.wanted(userId, upload, saved.landedOn()) : List.of();
        if (!wanted.isEmpty()) {
            keepLanded(session, wanted, saved.landedOn());
        }
        return ResponseEntity.ok(Map.of("received", received, "series", wanted));
    }

    /**
     * Il battito di un allenamento appena mandato (05/12, Luca: «Battito e grafici da Salute strada A»), con lo stesso
     * biglietto e la stessa finestra dei riepiloghi. Conta sul tetto dei lotti di allenamenti ({@code HealthRequestFilter}):
     * pesa fino a 64 KiB come loro. Risponde com'e' andata, senza dire niente dell'allenamento: «WRITTEN», o
     * «ALREADY_THERE» se un'altra fonte l'aveva gia', o «NOTHING_USABLE».
     */
    @PostMapping(value = "/series", consumes = "application/json")
    public ResponseEntity<?> syncSeries(@Valid @RequestBody HealthSeriesUpload upload, HttpSession session) {
        if (!enabled) return ResponseEntity.notFound().build();
        var userId = currentUser.get().id();
        Object stored = session.getAttribute(TICKET);
        if (!(stored instanceof Ticket ticket) || !ticket.userId().equals(userId)
                || !ticket.id().equals(upload.ticket()) || ticket.workoutWindow() == null
                || ticket.issuedAt().plus(TICKET_TTL).isBefore(Instant.now())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "STALE_READ"));
        }
        var outcome = series.save(userId, upload, ticket.workoutWindow(), landedOf(session, upload.externalId()));
        return ResponseEntity.ok(Map.of("outcome", outcome.name()));
    }

    private static void keepLanded(HttpSession session, List<String> wanted,
            Map<String, HealthWorkoutService.Landed> landedOn) {
        var kept = new LinkedHashMap<String, HealthWorkoutService.Landed>();
        if (session.getAttribute(LANDED) instanceof Map<?, ?> before) {
            before.forEach((id, landed) -> {
                if (id instanceof String one && landed instanceof HealthWorkoutService.Landed where) {
                    kept.put(one, where);
                }
            });
        }
        for (String id : wanted) {
            if (kept.size() >= MOST_LANDED_KEPT) {
                break;
            }
            kept.put(id, landedOn.get(id));
        }
        session.setAttribute(LANDED, kept);
    }

    private static HealthWorkoutService.Landed landedOf(HttpSession session, String externalId) {
        return session.getAttribute(LANDED) instanceof Map<?, ?> kept
                && kept.get(externalId) instanceof HealthWorkoutService.Landed landed ? landed : null;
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
            HealthWorkoutWindow workoutWindow) implements java.io.Serializable {}
}
