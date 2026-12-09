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
    private final HealthRateLimiter limiter;
    private final RateLimiter memory;
    private final CurrentUserProvider currentUser;
    private final boolean enabled;

    public HealthRequestFilter(HealthRateLimiter limiter, RateLimiter memory, CurrentUserProvider currentUser,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.limiter = limiter;
        this.memory = memory;
        this.currentUser = currentUser;
        this.enabled = enabled;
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
        boolean allowed = memory.tryConsumeFor(user.get().id(), workouts ? "health-workouts" : "health",
                workouts ? WORKOUTS_IN_MEMORY_PER_MINUTE : HEALTH_IN_MEMORY_PER_MINUTE, java.time.Duration.ofMinutes(1));
        if (!allowed || !limiter.tryConsume(user.get().id(), workouts ? "workouts" : "health",
                workouts ? WORKOUTS_PER_MINUTE : HEALTH_PER_MINUTE)) {
            response.setHeader("Retry-After", "60");
            response.setStatus(429);
            return;
        }
        // Il sonno e il battito a riposo hanno lo stesso tetto dei passi: sette giorni, non cento riepiloghi.
        boolean steps = path.endsWith("/steps") || path.endsWith("/sleep") || path.endsWith("/heart");
        if (!"POST".equals(request.getMethod()) || !steps && !workouts) {
            chain.doFilter(request, response);
            return;
        }
        // A byte limit is enforced even for chunked requests with no Content-Length (BoundedBody).
        byte[] body = app.myono.util.BoundedBody.read(request, workouts ? MAX_WORKOUT_BYTES : MAX_BYTES);
        if (body == null) { response.setStatus(413); return; }
        chain.doFilter(new HttpServletRequestWrapper(request) {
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
        }, response);
    }
}
