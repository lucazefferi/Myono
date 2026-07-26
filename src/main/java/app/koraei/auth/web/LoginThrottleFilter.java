package app.koraei.auth.web;

import app.koraei.common.ratelimit.RateLimiter;
import app.koraei.common.web.ClientIpResolver;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;


/**
 * Throttles login attempts before authentication happens (spec §7.2, §7.9).
 *
 * <p>Two limits apply together: a tight one per (IP, email) pair that stops password guessing
 * against one account, and a looser one per IP that stops credential stuffing spread across many
 * accounts. Both are needed — either alone leaves an obvious way around.
 *
 * <p>Note this deliberately protects the endpoint rather than making the password hash cheaper:
 * BCrypt stays at strength 12 and the flood is stopped here instead.
 */
@Component
public class LoginThrottleFilter extends OncePerRequestFilter {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");
    private static final String LOGIN_PATH = "/login";
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final long perIpAndEmail;
    private final long perIp;

    public LoginThrottleFilter(
            RateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            @Value("${app.ratelimit.login-per-minute-per-ip-email:5}") long perIpAndEmail,
            @Value("${app.ratelimit.login-per-minute-per-ip:30}") long perIp) {
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.perIpAndEmail = perIpAndEmail;
        this.perIp = perIp;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if (!isLoginSubmission(request)) {
            chain.doFilter(request, response);
            return;
        }

        String ip = clientIpResolver.resolve(request);
        String email = normalizedEmail(request.getParameter("username"));

        // Non-short-circuit '&': both buckets must be charged for this attempt, otherwise an
        // attacker who trips the first limit would stop consuming tokens from the second.
        boolean allowed = rateLimiter.tryConsume("login:ip:" + ip, perIp, WINDOW)
                & rateLimiter.tryConsume("login:ip-email:" + ip + "|" + email, perIpAndEmail, WINDOW);

        if (!allowed) {
            // Audit trail carries the IP but never the submitted password (spec §7.10).
            securityLog.warn("Login rate limit exceeded ip={} emailHash={}", ip, email.hashCode());
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("Too many login attempts. Please wait a minute and try again.");
            return;
        }

        chain.doFilter(request, response);
    }

    private boolean isLoginSubmission(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod()) && LOGIN_PATH.equals(request.getServletPath());
    }

    private String normalizedEmail(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
