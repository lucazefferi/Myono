package app.hybrx.config;

import app.hybrx.security.CurrentUserProvider;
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
    /** Lotti di allenamenti dal telefono per atleta in un minuto: pesano fino a 64 KiB l'uno. */
    static final int WORKOUTS_PER_MINUTE = 6;
    private final HealthRateLimiter limiter;
    private final CurrentUserProvider currentUser;
    private final boolean enabled;

    public HealthRequestFilter(HealthRateLimiter limiter, CurrentUserProvider currentUser,
            @Value("${app.health.enabled:false}") boolean enabled) {
        this.limiter = limiter;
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
        boolean workouts = path.endsWith("/workouts");
        if (!limiter.tryConsume(user.get().id(), workouts ? "workouts" : "health",
                workouts ? WORKOUTS_PER_MINUTE : HEALTH_PER_MINUTE)) {
            response.setHeader("Retry-After", "60");
            response.setStatus(429);
            return;
        }
        // Il sonno ha lo stesso tetto dei passi: sette numeri, non cento riepiloghi.
        boolean steps = path.endsWith("/steps") || path.endsWith("/sleep");
        if (!"POST".equals(request.getMethod()) || !steps && !workouts) {
            chain.doFilter(request, response);
            return;
        }
        // A byte limit is enforced even for chunked requests with no Content-Length (BoundedBody).
        byte[] body = app.hybrx.util.BoundedBody.read(request, workouts ? MAX_WORKOUT_BYTES : MAX_BYTES);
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
