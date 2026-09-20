package app.hybrx.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Resolves the client IP used as a rate-limiting key.
 *
 * <p>The application runs behind a reverse proxy that terminates TLS, so the address that matters
 * arrives in a header, and {@link HttpServletRequest#getRemoteAddr()} is what the framework's
 * {@code ForwardedHeaderFilter} made of it. This class used to say that delegating to the framework
 * kept us from trusting a value the client can set. It did not: Spring reads the RFC 7239
 * {@code Forwarded} header first, no proxy in front of us rewrites it, and the login throttle's
 * keys came from whatever the request said (security audit of September 2026, A-2).
 *
 * <p>What makes the value trustworthy now is {@code ForwardedHeaderHygieneFilter}, which runs
 * before the framework's filter: it removes {@code Forwarded} and keeps only the last hop of
 * {@code X-Forwarded-For} - the one appended by the edge proxy, the only hop we can vouch for.
 * This class stays the one place the address is read, so the rule has one home.
 */
@Component
public class ClientIpResolver {

    public String resolve(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr != null ? remoteAddr : "unknown";
    }
}
