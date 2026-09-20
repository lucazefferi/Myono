package app.hybrx.config;

import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;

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

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !PATH.equals(request.getRequestURI()) || !"POST".equalsIgnoreCase(request.getMethod());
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
