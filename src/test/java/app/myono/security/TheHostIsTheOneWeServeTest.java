package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import app.myono.config.ForwardedHeaderHygieneFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * L'host dei redirect è il nostro, qualunque cosa dica la richiesta.
 *
 * <p><b>Scan S-111.</b> {@code X-Forwarded-Host} e {@code X-Forwarded-Port} passavano al filtro del
 * framework così come arrivavano: con {@code X-Forwarded-Host: evil.example} un {@code
 * redirect:/dashboard} usciva come {@code Location: https://evil.example/dashboard}. Railway però
 * l'header lo imposta lui, con l'host originale (docs.railway.com, «Specs & Limits»), quindi
 * toglierlo e basta avrebbe appoggiato ogni redirect sull'header {@code Host} che arriva al
 * contenitore, che nessuna documentazione promette. Resta quando nomina l'host pubblico
 * ({@code app.public-base-url}); la porta non serve mai, perché dietro al proxy è quella di
 * {@code https}.
 *
 * <p>La catena è quella vera: pulizia, filtro del framework, e un redirect scritto come lo scrive
 * l'applicazione.
 */
class TheHostIsTheOneWeServeTest {

    private static final String PUBLIC = "https://www.myono.it";

    /** Where a redirect to /dashboard points, through the real chain. */
    private static String redirectFrom(String publicBaseUrl, MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new MockFilterChain(new jakarta.servlet.http.HttpServlet() {},
                new ForwardedHeaderHygieneFilter(publicBaseUrl), new ForwardedHeaderFilter(),
                new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain c)
                            throws java.io.IOException {
                        s.sendRedirect("/dashboard");
                    }
                }).doFilter(request, response);
        return response.getHeader("Location");
    }

    /** A request as Railway hands it over: TLS ended at the edge, the original host in the header. */
    private static MockHttpServletRequest fromTheEdge(String host, String forwardedHost) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/plans");
        request.setServerName(host);
        request.setServerPort(8080);
        request.addHeader("Host", host + ":8080");
        request.addHeader("X-Forwarded-Proto", "https");
        if (forwardedHost != null) {
            request.addHeader("X-Forwarded-Host", forwardedHost);
        }
        return request;
    }

    @Test
    @DisplayName("un X-Forwarded-Host scritto dal client non decide l'host del redirect")
    void aForgedHostIsIgnored() throws Exception {
        assertThat(redirectFrom(PUBLIC, fromTheEdge("www.myono.it", "evil.example")))
                .isEqualTo("https://www.myono.it/dashboard");
    }

    @Test
    @DisplayName("quello che nomina l'host pubblico vale, anche se il contenitore riceve un altro Host")
    void theEdgeHeaderStillCounts() throws Exception {
        assertThat(redirectFrom(PUBLIC, fromTheEdge("10.0.0.9", "www.myono.it")))
                .isEqualTo("https://www.myono.it/dashboard");
    }

    @Test
    @DisplayName("un elenco con dentro un host estraneo non vale, nemmeno se l'ultimo è il nostro")
    void aListWithAStrangerIsIgnored() throws Exception {
        assertThat(redirectFrom(PUBLIC, fromTheEdge("www.myono.it", "evil.example, www.myono.it")))
                .isEqualTo("https://www.myono.it/dashboard");
    }

    @Test
    @DisplayName("X-Forwarded-Port non sposta la porta: dietro al proxy è quella di https")
    void theForwardedPortIsIgnored() throws Exception {
        MockHttpServletRequest request = fromTheEdge("www.myono.it", "www.myono.it");
        request.addHeader("X-Forwarded-Port", "8443");

        assertThat(redirectFrom(PUBLIC, request)).isEqualTo("https://www.myono.it/dashboard");
    }

    /**
     * L'indirizzo pubblico può essere più di uno, separati da una virgola: dal 12/11 al 22/11 erano due, il sito e il
     * dominio di prima del cambio di nome, che l'app vecchia apriva. Con uno solo configurato, i redirect dell'altro
     * tornavano ad appoggiarsi sull'header {@code Host}, che è quello che S-111 aveva tolto.
     */
    @Test
    @DisplayName("con due indirizzi pubblici vale l'X-Forwarded-Host di ognuno dei due, e ognuno resta sul suo")
    void bothPublicHostsCount() throws Exception {
        String both = "https://www.myono.it, https://app.myono.it";

        assertThat(redirectFrom(both, fromTheEdge("10.0.0.9", "www.myono.it")))
                .isEqualTo("https://www.myono.it/dashboard");
        assertThat(redirectFrom(both, fromTheEdge("10.0.0.9", "app.myono.it")))
                .isEqualTo("https://app.myono.it/dashboard");
        assertThat(redirectFrom(both, fromTheEdge("10.0.0.9", "evil.example")))
                .isEqualTo("https://10.0.0.9/dashboard");
        assertThat(redirectFrom(both, fromTheEdge("10.0.0.9", "evil.example, www.myono.it")))
                .isEqualTo("https://10.0.0.9/dashboard");
    }

    @Test
    @DisplayName("senza un host pubblico configurato, nessun X-Forwarded-Host vale")
    void withoutAPublicHostNoneCounts() throws Exception {
        assertThat(redirectFrom("", fromTheEdge("localhost", "evil.example")))
                .isEqualTo("https://localhost/dashboard");
    }
}
