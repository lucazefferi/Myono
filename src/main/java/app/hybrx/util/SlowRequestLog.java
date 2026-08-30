package app.hybrx.util;

import java.io.IOException;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * How long a request really took, end to end, and how much of that the controller can account for.
 *
 * <p>Written because the first attempt at this measured the wrong thing. {@link RenderTrace} times
 * the controller, and a controller returns a view <em>name</em>: Thymeleaf has not rendered a
 * character at that point, and nothing has reached the socket. So a page whose model is built in
 * 300 ms and which then spends fourteen seconds somewhere after the {@code return} produced no line
 * at all — and an absent line reads exactly like a fast page.
 *
 * <p>This sits at the outside of the chain instead, so what it measures is what the athlete waits
 * for. Put beside the controller's own figure the answer is unambiguous:
 *
 * <ul>
 *   <li><b>controller ≈ total</b> — the time is in building the model, and the phase names say which
 *       part of it;
 *   <li><b>controller ≪ total</b> — the time is after the controller: view rendering, the response
 *       being written, a filter, or the request waiting to be accepted at all. None of those would
 *       be fixed by rewriting queries, which is the change a load-test report recommended.
 * </ul>
 *
 * <p>Every request, not only the dashboard. A stall that turns out to be infrastructural will show
 * on whatever happened to be in flight, and an instrument that only watches the page we suspect is
 * an instrument that can only confirm the suspicion.
 *
 * <p>Quiet by construction: below the threshold nothing is formatted and nothing is written. The
 * line carries a URI, two durations and phase names from the source — no id, no address, no figure
 * belonging to anybody.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SlowRequestLog extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SlowRequestLog.class);

    private final Duration threshold;

    public SlowRequestLog(@Value("${app.slow-request-ms:2000}") long thresholdMillis) {
        this.threshold = Duration.ofMillis(thresholdMillis);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {

        long started = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long total = (System.nanoTime() - started) / 1_000_000;
            if (total >= threshold.toMillis()) {
                report(request, response, total);
            }
        }
    }

    /**
     * One line, whatever we know about the request.
     *
     * <p>The controller's breakdown when there is one — most requests are not the dashboard and will
     * not have left a trace — and the difference between the two figures either way, which is the
     * number the whole exercise is about.
     */
    private void report(HttpServletRequest request, HttpServletResponse response, long total) {
        Object left = request.getAttribute(RenderTrace.ATTRIBUTE);
        if (left instanceof RenderTrace trace) {
            long controller = trace.elapsedMillis();
            log.warn("Slow request {} {}: {} ms total, {} ms in the controller, {} ms after it;"
                            + " phases in ms: {} (status {})",
                    request.getMethod(), request.getRequestURI(), total, controller,
                    total - controller, trace.phases(), response.getStatus());
            return;
        }
        log.warn("Slow request {} {}: {} ms total, no controller breakdown (status {})",
                request.getMethod(), request.getRequestURI(), total, response.getStatus());
    }

    /**
     * Static assets are not worth a line. They are served by the container from a file and a slow one
     * is a network fact about one visitor, not something this application can act on.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/css/") || path.startsWith("/js/") || path.startsWith("/fonts/")
                || path.startsWith("/img/") || path.startsWith("/vendor/");
    }
}
