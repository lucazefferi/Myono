package app.myono.config;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Leaves the framework's forwarded-header handling only the values the edge proxy vouches for.
 *
 * <p>Three things, before {@code ForwardedHeaderFilter} runs:
 *
 * <ul>
 *   <li>the RFC 7239 {@code Forwarded} header is hidden. Spring reads it with precedence over
 *       {@code X-Forwarded-For}, and no proxy in front of this application rewrites it, so its
 *       content was whatever the request said;</li>
 *   <li>{@code X-Forwarded-For} is reduced to its last element - the hop the edge proxy appended,
 *       the only one that can be vouched for. Anything before it was already in the request when it
 *       reached the edge;</li>
 *   <li>{@code X-Forwarded-Host} stays only when it names a public host ({@code app.public-base-url}, one
 *       or more; from 12/11 to 22/11 also the domain of before the change of name), and
 *       {@code X-Forwarded-Port} never does (scan S-111). Both went through as they came, and the
 *       request decided the host of every absolute redirect. The host is not simply hidden because
 *       Railway sets it, with the original host (docs.railway.com, "Specs &amp; Limits"), and no
 *       document promises that the {@code Host} header the container receives is that same host.
 *       The port behind the edge is the one of {@code https}, which {@code X-Forwarded-Proto}
 *       already says.</li>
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
    static final String X_FORWARDED_HOST = "X-Forwarded-Host";
    static final String X_FORWARDED_PORT = "X-Forwarded-Port";

    /** The hosts of {@code app.public-base-url}, lower case; empty when none is configured. */
    private final java.util.Set<String> publicHosts;

    /** With no public host: no {@code X-Forwarded-Host} is ever believed. */
    public ForwardedHeaderHygieneFilter() {
        this("");
    }

    /** @param publicBaseUrl {@code app.public-base-url}: the address the world reaches this through, or several separated by commas */
    public ForwardedHeaderHygieneFilter(String publicBaseUrl) {
        this.publicHosts = publicBaseUrl == null ? java.util.Set.of()
                : Arrays.stream(publicBaseUrl.split(","))
                        .map(ForwardedHeaderHygieneFilter::hostOf)
                        .filter(host -> !host.isEmpty())
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /** The host of a configured URL, or empty when there is none or it cannot be read. */
    static String hostOf(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        try {
            String host = URI.create(url.strip()).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        chain.doFilter(new Cleaned(request, publicHosts), response);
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

        private final boolean hostVouchedFor;

        Cleaned(HttpServletRequest request, java.util.Set<String> publicHosts) {
            super(request);
            this.hostVouchedFor = namesOnly(publicHosts, Collections.list(request.getHeaders(X_FORWARDED_HOST)));
        }

        /**
         * Whether every value of the header, on every line, is one of the public hosts. A list with a
         * stranger in it is not vouched for: Spring takes the first value, and which one the edge
         * appended is not something to guess.
         */
        private static boolean namesOnly(java.util.Set<String> publicHosts, List<String> lines) {
            if (publicHosts.isEmpty() || lines.isEmpty()) {
                return false;
            }
            return lines.stream()
                    .flatMap(line -> Arrays.stream(line.split(",")))
                    .map(value -> value.strip().toLowerCase(Locale.ROOT))
                    .allMatch(publicHosts::contains);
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

        private boolean hidden(String name) {
            return FORWARDED.equalsIgnoreCase(name) || X_FORWARDED_PREFIX.equalsIgnoreCase(name)
                    || X_FORWARDED_PORT.equalsIgnoreCase(name)
                    || (X_FORWARDED_HOST.equalsIgnoreCase(name) && !hostVouchedFor);
        }
    }
}
