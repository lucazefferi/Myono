package app.aicoach.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Resolves the client IP used as a rate-limiting key.
 *
 * <p>The app always runs behind a reverse proxy that terminates TLS (Caddy, spec §14.3), and
 * {@code server.forward-headers-strategy=framework} makes Spring apply {@code X-Forwarded-For}
 * before the request reaches us. That means {@link HttpServletRequest#getRemoteAddr()} is already
 * the real client address, and we must <em>not</em> parse the header ourselves: doing so would
 * trust a value the client can freely set, letting anyone bypass the login throttle by sending a
 * different fake IP on each attempt.
 */
@Component
public class ClientIpResolver {

    public String resolve(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr != null ? remoteAddr : "unknown";
    }
}
