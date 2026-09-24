package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;

import app.hybrx.config.ForwardedHeaderHygieneFilter;
import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;

/**
 * Sei tentativi di accesso con indirizzi inoltrati diversi a ogni richiesta, e il sesto è un 429.
 *
 * <p>È la prova che l'audit di settembre 2026 (A-2) chiedeva e che non c'era: il test del throttle
 * <em>mockava</em> {@code ClientIpResolver}, quindi il percorso che decide l'indirizzo non era mai
 * esercitato. Qui la catena è quella vera — pulizia degli header, filtro del framework, throttle
 * con il risolutore e il limitatore veri — e cambiano solo gli header che una richiesta può portare.
 */
class TheClientIpCannotBeForgedTest {

    private static MockHttpServletRequest login(String forwarded, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setServletPath("/login");
        request.setRemoteAddr("10.0.0.5"); // the edge proxy, as the TCP peer
        request.setParameter("username", "mario@example.com");
        request.setParameter("password", "x");
        if (forwarded != null) {
            request.addHeader("Forwarded", forwarded);
        }
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }

    private static int status(LoginThrottleFilter throttle, MockHttpServletRequest request)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain(new jakarta.servlet.http.HttpServlet() {},
                new ForwardedHeaderHygieneFilter(), new ForwardedHeaderFilter(), throttle);
        chain.doFilter(request, response);
        return response.getStatus();
    }

    @Test
    @DisplayName("un Forwarded diverso a ogni tentativo non apre un secchio nuovo: il sesto e' 429")
    void aDifferentForwardedHeaderEachTimeDoesNotHelp() throws Exception {
        LoginThrottleFilter throttle = new LoginThrottleFilter(new RateLimiter(),
                new ClientIpResolver(), 5, 30);
        List<Integer> statuses = new ArrayList<>();

        for (int i = 1; i <= 6; i++) {
            statuses.add(status(throttle,
                    login("for=198.51.100." + i, "198.51.100." + (10 + i) + ", 203.0.113.7")));
        }

        assertThat(statuses.subList(0, 5)).as("i primi cinque passano").doesNotContain(429);
        assertThat(statuses.get(5)).as("il sesto no, qualunque cosa dica l'header").isEqualTo(429);
    }

    @Test
    @DisplayName("l'indirizzo che conta e' l'ultimo hop di X-Forwarded-For, mai il Forwarded")
    void theAddressIsTheLastHop() throws Exception {
        MockHttpServletRequest request = login("for=1.2.3.4", "9.9.9.9, 8.8.8.8, 203.0.113.7");
        String[] seen = new String[1];
        MockFilterChain chain = new MockFilterChain(new jakarta.servlet.http.HttpServlet() {},
                new ForwardedHeaderHygieneFilter(), new ForwardedHeaderFilter(),
                new org.springframework.web.filter.OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest r,
                            jakarta.servlet.http.HttpServletResponse s, jakarta.servlet.FilterChain c) {
                        seen[0] = new ClientIpResolver().resolve(r);
                    }
                });

        chain.doFilter(request, new MockHttpServletResponse());

        assertThat(seen[0]).isEqualTo("203.0.113.7");
    }

    @Test
    @DisplayName("senza header inoltrati resta l'indirizzo del peer TCP")
    void withoutForwardedHeadersThePeerIsTheClient() throws Exception {
        MockHttpServletRequest request = login(null, null);
        String[] seen = new String[1];
        MockFilterChain chain = new MockFilterChain(new jakarta.servlet.http.HttpServlet() {},
                new ForwardedHeaderHygieneFilter(), new ForwardedHeaderFilter(),
                new org.springframework.web.filter.OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest r,
                            jakarta.servlet.http.HttpServletResponse s, jakarta.servlet.FilterChain c) {
                        seen[0] = new ClientIpResolver().resolve(r);
                    }
                });

        chain.doFilter(request, new MockHttpServletResponse());

        assertThat(seen[0]).isEqualTo("10.0.0.5");
    }

    @Test
    @DisplayName("le proprieta' lasciano i due filtri alla configurazione, nell'ordine giusto")
    void theStrategyIsOursToOrder() throws Exception {
        assertThat(java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/application.properties")))
                .contains("server.forward-headers-strategy=none");
        String config = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/hybrx/config/SecurityConfig.java"));
        // Found first, then compared: a string that is not there has index -1, which is "less than"
        // anything, and the order assertion passed on its own the day the registration changed.
        int hygiene = config.indexOf("new FilterRegistrationBean<>(new ForwardedHeaderHygieneFilter(");
        assertThat(hygiene).isNotNegative()
                .isLessThan(config.indexOf("new org.springframework.web.filter.ForwardedHeaderFilter()"));
    }
}
