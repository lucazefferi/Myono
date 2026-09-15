package app.hybrx.config;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.util.RateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Runs after Spring Security: reject abusive bodies before JSON parsing, with no payload logging. */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class HealthRequestFilter extends OncePerRequestFilter {
    public static final int MAX_BYTES = 4096;
    public static final int MAX_WORKOUT_BYTES = 65536;
    private final RateLimiter limiter;
    private final CurrentUserProvider currentUser;
    private final boolean enabled;
    private final boolean workoutsEnabled;

    public HealthRequestFilter(RateLimiter limiter, CurrentUserProvider currentUser,
            @Value("${app.health.enabled:false}") boolean enabled,
            @Value("${app.health.workouts-enabled:false}") boolean workoutsEnabled) {
        this.limiter = limiter;
        this.currentUser = currentUser;
        this.enabled = enabled;
        this.workoutsEnabled = workoutsEnabled;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/health/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws IOException, ServletException {
        response.setHeader("Cache-Control", "no-store");
        if (!enabled) { response.setStatus(404); return; }
        String path = request.getServletPath();
        if (path.startsWith("/api/health/workouts") && !workoutsEnabled) {
            response.setStatus(404);
            return;
        }
        var user = currentUser.find();
        if (user.isEmpty()) { response.setStatus(401); return; }
        if (!limiter.tryConsume("health:" + user.get().id(), 12, Duration.ofMinutes(1))) {
            response.setHeader("Retry-After", "60");
            response.setStatus(429);
            return;
        }
        boolean steps = path.endsWith("/steps");
        boolean workouts = path.endsWith("/workouts");
        if (!"POST".equals(request.getMethod()) || !steps && !workouts) {
            chain.doFilter(request, response);
            return;
        }
        int maxBytes = workouts ? MAX_WORKOUT_BYTES : MAX_BYTES;
        if (request.getContentLengthLong() > maxBytes) { response.setStatus(413); return; }
        // A byte limit is enforced even for chunked requests with no Content-Length.
        byte[] body = request.getInputStream().readNBytes(maxBytes + 1);
        if (body.length > maxBytes) { response.setStatus(413); return; }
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
