package app.hybrx.config;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Leaves the framework's forwarded-header handling only the values the edge proxy vouches for.
 *
 * <p>Two things, before {@code ForwardedHeaderFilter} runs:
 *
 * <ul>
 *   <li>the RFC 7239 {@code Forwarded} header is hidden. Spring reads it with precedence over
 *       {@code X-Forwarded-For}, and no proxy in front of this application rewrites it, so its
 *       content was whatever the request said;</li>
 *   <li>{@code X-Forwarded-For} is reduced to its last element - the hop the edge proxy appended,
 *       the only one that can be vouched for. Anything before it was already in the request when it
 *       reached the edge.</li>
 * </ul>
 *
 * <p>Security audit of September 2026, A-2. The rule the resolver relied on - "the framework has
 * applied the headers, so {@code getRemoteAddr()} is the client" - becomes true here.
 */
public class ForwardedHeaderHygieneFilter extends OncePerRequestFilter {

    static final String FORWARDED = "Forwarded";
    static final String X_FORWARDED_FOR = "X-Forwarded-For";
    /**
     * Hidden like {@code Forwarded}: no proxy of ours sets it, and a value with {@code ;} or
     * {@code //} made the path look different from {@code /login} to the throttle while Spring
     * Security still treated it as the sign-in (scan S-025).
     */
    static final String X_FORWARDED_PREFIX = "X-Forwarded-Prefix";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        chain.doFilter(new Cleaned(request), response);
    }

    /** The last hop of a comma-separated forwarded list, or null when there is none. */
    static String lastHop(String forwardedFor) {
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return null;
        }
        String[] hops = forwardedFor.split(",");
        String last = hops[hops.length - 1].strip();
        return last.isEmpty() ? null : last;
    }

    private static final class Cleaned extends HttpServletRequestWrapper {

        Cleaned(HttpServletRequest request) {
            super(request);
        }

        @Override
        public String getHeader(String name) {
            if (hidden(name)) {
                return null;
            }
            if (X_FORWARDED_FOR.equalsIgnoreCase(name)) {
                return lastHop(allLines(name));
            }
            return super.getHeader(name);
        }

        /**
         * Every line of the header, joined. {@code getHeader} returns only the first: when the edge
         * appends its hop as a line of its own, the first line is the one the client wrote, and
         * the "last hop" of it was the client's choice (scan S-025).
         */
        private String allLines(String name) {
            List<String> lines = Collections.list(super.getHeaders(name));
            return lines.isEmpty() ? null : String.join(",", lines);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (hidden(name)) {
                return Collections.emptyEnumeration();
            }
            if (X_FORWARDED_FOR.equalsIgnoreCase(name)) {
                String last = lastHop(allLines(name));
                return last == null ? Collections.emptyEnumeration()
                        : Collections.enumeration(List.of(last));
            }
            return super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            List<String> names = Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !hidden(name))
                    .toList();
            return Collections.enumeration(names);
        }

        private static boolean hidden(String name) {
            return FORWARDED.equalsIgnoreCase(name) || X_FORWARDED_PREFIX.equalsIgnoreCase(name);
        }
    }
}
