package app.aicoach.common.web;

import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import app.aicoach.common.CurrentUserPrincipal;

/**
 * Tags every request with a correlation id and, when authenticated, the user id (spec §12.2).
 *
 * <p>The correlation id is returned in a response header and included in error payloads, so a user
 * reporting a problem can quote one value that pins down the exact request in the logs. Only these
 * two identifiers go into the MDC — never passwords, tokens, chat content or biometric values.
 *
 * <p>Order 10 places this filter after the Spring Security chain (order -100), so the security
 * context is already populated when we read it.
 */
@Component
@Order(10)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_CORRELATION_ID = "correlationId";
    public static final String MDC_USER_ID = "userId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String correlationId = UUID.randomUUID().toString();
        MDC.put(MDC_CORRELATION_ID, correlationId);
        response.setHeader(HEADER, correlationId);
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof CurrentUserPrincipal principal) {
                MDC.put(MDC_USER_ID, principal.userId().toString());
            }
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_CORRELATION_ID);
            MDC.remove(MDC_USER_ID);
        }
    }
}
