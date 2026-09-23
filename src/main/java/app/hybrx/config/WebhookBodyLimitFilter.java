package app.hybrx.config;

import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refuses an oversized body on the public webhook before anything reads it.
 *
 * <p>Jackson deserialises a {@code @RequestBody} before the controller runs, and the multipart
 * limits do not apply to JSON, so the rate limiter in the controller came after the expensive part.
 * A Strava event is a few hundred bytes; eight kilobytes is generous. Security audit of September
 * 2026, M-5.
 */
public class WebhookBodyLimitFilter extends OncePerRequestFilter {

    static final long MAX_BODY_BYTES = 8 * 1024;
    static final String PATH = "/webhooks/strava";

    /**
     * Only the webhook's POST, compared on the <b>decoded</b> path.
     *
     * <p>It used to compare {@code getRequestURI()}, the raw path, while the filter mapping, Spring
     * Security and Spring MVC all work on the decoded one: {@code /webhooks/%73trava} reached the
     * controller with no ceiling at all, and three 228 MB requests ended the process (scan S-012).
     * The path within the application, decoded, is the one the request is routed by - the same
     * reading {@code HealthRequestFilter} and {@code LoginThrottleFilter} use, for the reasons
     * written there.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        return !PATH.equals(path) || !"POST".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        long length = request.getContentLengthLong();
        if (length > MAX_BODY_BYTES || length < 0) {
            // Unknown length is refused too: a chunked body has no declared size to check.
            response.setStatus(413);
            return;
        }
        chain.doFilter(request, response);
    }
}
