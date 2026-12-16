package app.myono.config;

import app.myono.security.CurrentUserProvider;
import app.myono.util.RateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/** Runs after Spring Security: reject abusive bodies before JSON parsing, with no payload logging. */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class HealthRequestFilter extends OncePerRequestFilter {
    public static final int MAX_BYTES = 4096;
    public static final int MAX_WORKOUT_BYTES = 65536;
    /**
     * Sleep and heart days (16/12): seven nights of up to {@code HealthSleepUpload.MAX_STAGES} stages and seven days of
     * twelve two-hour slots. Under the steps' 4 KiB every sync with stages stopped at a 413; a full week is about 66 KiB.
     */
    public static final int MAX_DAYS_BYTES = 98304;
    /** Richieste della salute (consenso, passi, sonno) per atleta in un minuto; docs/prodotto/LIMITI.md. */
    static final int HEALTH_PER_MINUTE = 12;
    /** Lotti di allenamenti dal telefono, e serie del battito (05/12), per atleta in un minuto: fino a 64 KiB l'uno. */
    static final int WORKOUTS_PER_MINUTE = 6;
    /**
     * Il secchio in memoria davanti a quello del database (14/11), per atleta in un minuto: il doppio di
     * {@link #HEALTH_PER_MINUTE}, perché il database conta per minuto di calendario e la memoria per minuto dalla prima
     * richiesta, e in sessanta secondi a cavallo di due minuti il database ne lascia passare il doppio. Così la memoria non
     * rifiuta mai quello che il database lascerebbe passare.
     */
    static final int HEALTH_IN_MEMORY_PER_MINUTE = 24;
    /** Lo stesso per i lotti di allenamenti: il doppio di {@link #WORKOUTS_PER_MINUTE}. */
    static final int WORKOUTS_IN_MEMORY_PER_MINUTE = 12;
    /**
     * Phone syncs in flight across the whole server (10/12): six of the ten database connections, so pages keep the other
     * four when a crowd of phones opens the app at once. From {@code app.health.most-at-once}; docs/prodotto/LIMITI.md.
     */
    static final int MOST_AT_ONCE = 6;
    private final HealthRateLimiter limiter;
    private final RateLimiter memory;
    private final CurrentUserProvider currentUser;
    private final boolean enabled;

    /** How long a request waits for a place before the 503: the place is free in a few tens of milliseconds. */
    static final java.time.Duration MOST_WAIT = java.time.Duration.ofSeconds(2);
    private final java.util.concurrent.Semaphore places;
    private final java.time.Duration wait;

    @org.springframework.beans.factory.annotation.Autowired
    public HealthRequestFilter(HealthRateLimiter limiter, RateLimiter memory, CurrentUserProvider currentUser,
            @Value("${app.health.enabled:false}") boolean enabled,
            @Value("${app.health.most-at-once:" + MOST_AT_ONCE + "}") int mostAtOnce) {
        this.limiter = limiter;
        this.memory = memory;
        this.currentUser = currentUser;
        this.enabled = enabled;
        this.places = new java.util.concurrent.Semaphore(mostAtOnce, true);
        this.wait = MOST_WAIT;
    }

    /** With the default ceiling, for the tests that are not about it. */
    public HealthRequestFilter(HealthRateLimiter limiter, RateLimiter memory, CurrentUserProvider currentUser,
            boolean enabled) {
        this(limiter, memory, currentUser, enabled, MOST_AT_ONCE);
    }

    HealthRequestFilter(HealthRateLimiter limiter, RateLimiter memory, CurrentUserProvider currentUser, boolean enabled,
            java.util.concurrent.Semaphore places, java.time.Duration wait) {
        this.limiter = limiter;
        this.memory = memory;
        this.currentUser = currentUser;
        this.enabled = enabled;
        this.places = places;
        this.wait = wait;
    }

    /**
     * The path within the application, not {@code getServletPath()}.
     *
     * <p>Same correction as {@code LoginThrottleFilter}, and for the same reason: the servlet path
     * is empty under MockMvc, and empty again the day the dispatcher is mapped anywhere but "/".
     * This filter is what bounds the request body and charges the rate limit, so a path expression
     * that quietly stops matching makes both fail open, in silence. It also stops the tests having
     * to hand the path over by hand, which proved the filter could read a field and not that it
     * runs where it must.
     */
    static String pathOf(HttpServletRequest request) {
        return UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !pathOf(request).startsWith("/api/health/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws IOException, ServletException {
        response.setHeader("Cache-Control", "no-store");
        if (!enabled) { response.setStatus(404); return; }
        String path = pathOf(request);
        var user = currentUser.find();
        if (user.isEmpty()) { response.setStatus(401); return; }
        // Il battito di un allenamento (05/12, /series) pesa come un lotto di riepiloghi, e conta con loro: tre serie e
        // un lotto per lettura stanno nei sei al minuto.
        boolean workouts = path.endsWith("/workouts") || path.endsWith("/series");
        // Prima la memoria, poi il database (14/11). Il contatore del database scrive una riga anche quando risponde 429
        // (un INSERT ... ON CONFLICT), e un client che martella le richieste rifiutate scriveva WAL e lavoro per il
        // vacuum a ogni colpo. Il secchio in memoria è più largo e si svuota a ogni rilascio: ferma il martello senza
        // toccare il disco, e il conto che vale fra le repliche e i rilasci resta quello del database.
        if (!memory.tryConsumeFor(user.get().id(), workouts ? "health-workouts" : "health",
                workouts ? WORKOUTS_IN_MEMORY_PER_MINUTE : HEALTH_IN_MEMORY_PER_MINUTE, java.time.Duration.ofMinutes(1))) {
            tooMany(response);
            return;
        }
        HttpServletRequest bounded = bounded(request, path, workouts);
        if (bounded == null) { response.setStatus(413); return; }
        // The place comes after the body is read, so a slow upload does not hold one, and before the database limit, so the
        // phone's retry after a busy answer is not a spent request there.
        if (!takeAPlace()) {
            response.setHeader("Retry-After", String.valueOf(app.myono.exception.ServerBusyException.RETRY_AFTER.toSeconds()));
            response.setStatus(503);
            response.setContentType("application/json");
            response.getWriter().write("{\"code\":\"BUSY\"}");
            return;
        }
        try {
            if (!limiter.tryConsume(user.get().id(), workouts ? "workouts" : "health",
                    workouts ? WORKOUTS_PER_MINUTE : HEALTH_PER_MINUTE)) {
                tooMany(response);
                return;
            }
            chain.doFilter(bounded, response);
        } finally {
            places.release();
        }
    }

    private static void tooMany(HttpServletResponse response) {
        response.setHeader("Retry-After", "60");
        response.setStatus(429);
    }

    /** A place among the syncs in flight, waiting at most {@link #wait}. */
    private boolean takeAPlace() {
        try {
            return places.tryAcquire(wait.toNanos(), java.util.concurrent.TimeUnit.NANOSECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** The request with its body read within the bound, or null when the body is over it; other requests as they came. */
    private static HttpServletRequest bounded(HttpServletRequest request, String path, boolean workouts) throws IOException {
        boolean days = path.endsWith("/sleep") || path.endsWith("/heart");
        boolean steps = path.endsWith("/steps");
        if (!"POST".equals(request.getMethod()) || !steps && !days && !workouts) return request;
        // A byte limit is enforced even for chunked requests with no Content-Length (BoundedBody).
        byte[] body = app.myono.util.BoundedBody.read(request,
                workouts ? MAX_WORKOUT_BYTES : days ? MAX_DAYS_BYTES : MAX_BYTES);
        if (body == null) return null;
        return new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() {
                var input = new ByteArrayInputStream(body);
                return new ServletInputStream() {
                    @Override public int read() { return input.read(); }
                    @Override public int read(byte[] b, int off, int len) { return input.read(b, off, len); }
                    @Override public boolean isFinished() { return input.available() == 0; }
                    @Override public boolean isReady() { return true; }
                    @Override public void setReadListener(ReadListener listener) {
                        throw new IllegalStateException("Synchronous health endpoint");
                    }
                };
            }
        };
    }
}
