package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import app.myono.security.LoginThrottleFilter;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * La porta di Cloudflare (21/11, DA-FARE §95) sulla catena vera: la porta, l'igiene delle intestazioni inoltrate, il
 * filtro di Spring e chi legge l'indirizzo, con il risolutore vero. Cambiano solo le intestazioni che una richiesta può
 * portare, come in {@code TheClientIpCannotBeForgedTest}.
 */
class OriginGateTest {

    private static final String SECRET = "un-segreto-lungo-di-prova-per-la-porta";
    /** Il passaggio che Railway aggiunge: dietro Cloudflare è l'indirizzo di Cloudflare. */
    private static final String CLOUDFLARE = "172.70.1.1";

    private static MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.setRemoteAddr("10.0.0.5");
        request.addHeader("X-Forwarded-For", CLOUDFLARE);
        return request;
    }

    private static MockHttpServletRequest throughCloudflare(String secret, String athlete) {
        MockHttpServletRequest request = request("GET", "/dashboard");
        request.addHeader(OriginGate.ORIGIN_HEADER, secret);
        request.addHeader(OriginGate.CF_CONNECTING_IP, athlete);
        return request;
    }

    /** Quello che vede chi viene dopo: l'indirizzo e le intestazioni del segreto. */
    private record Seen(int status, String ip, List<String> secretHeaders, boolean reached) {
    }

    private static Seen run(OriginGate gate, MockHttpServletRequest request) throws Exception {
        String[] ip = new String[1];
        List<String> headers = new ArrayList<>();
        boolean[] reached = new boolean[1];
        MockHttpServletResponse response = new MockHttpServletResponse();
        new MockFilterChain(new HttpServlet() { }, gate, new ForwardedHeaderHygieneFilter(), new ForwardedHeaderFilter(),
                new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain c) {
                        reached[0] = true;
                        ip[0] = new ClientIpResolver().resolve(r);
                        if (r.getHeader(OriginGate.ORIGIN_HEADER) != null) {
                            headers.add("getHeader");
                        }
                        if (r.getHeaders(OriginGate.ORIGIN_HEADER).hasMoreElements()) {
                            headers.add("getHeaders");
                        }
                        Collections.list(r.getHeaderNames()).stream()
                                .filter(OriginGate.ORIGIN_HEADER::equalsIgnoreCase).forEach(name -> headers.add("names"));
                    }
                }).doFilter(request, response);
        return new Seen(response.getStatus(), ip[0], headers, reached[0]);
    }

    @Test
    @DisplayName("spenta, senza il segreto: l'indirizzo è l'ultimo passaggio, come prima, anche con CF-Connecting-IP")
    void switchedOffNothingChanges() throws Exception {
        Seen seen = run(new OriginGate("", false), throughCloudflare("qualunque", "198.51.100.7"));

        assertThat(seen.reached()).isTrue();
        assertThat(seen.ip()).isEqualTo(CLOUDFLARE);
    }

    @Test
    @DisplayName("con il segreto giusto l'indirizzo è quello che dice Cloudflare, e il segreto non arriva a nessuno")
    void throughCloudflareTheAthletesAddress() throws Exception {
        Seen seen = run(new OriginGate(SECRET, false), throughCloudflare(SECRET, "198.51.100.7"));

        assertThat(seen.ip()).isEqualTo("198.51.100.7");
        assertThat(seen.secretHeaders()).as("né getHeader, né getHeaders, né l'elenco dei nomi").isEmpty();

        Seen v6 = run(new OriginGate(SECRET, false), throughCloudflare(SECRET, "2001:db8::1"));
        assertThat(ClientIpResolver.networkOf(v6.ip())).as("un IPv6 si conta per /64, senza parentesi")
                .isEqualTo("20010db800000000::/64");
    }

    @Test
    @DisplayName("un segreto sbagliato, o un CF-Connecting-IP che non è un indirizzo, non cambiano l'indirizzo")
    void aForgedHeaderIsNotBelieved() throws Exception {
        OriginGate gate = new OriginGate(SECRET, false);

        assertThat(run(gate, throughCloudflare("sbagliato", "198.51.100.7")).ip()).isEqualTo(CLOUDFLARE);
        assertThat(run(gate, throughCloudflare(SECRET + "x", "198.51.100.7")).ip()).isEqualTo(CLOUDFLARE);
        assertThat(run(gate, throughCloudflare(SECRET, "example.com")).ip()).as("un nome non è un indirizzo")
                .isEqualTo(CLOUDFLARE);
        assertThat(run(gate, throughCloudflare(SECRET, "198.51.100.7, 1.2.3.4")).ip()).isEqualTo(CLOUDFLARE);
    }

    @Test
    @DisplayName("obbligatoria: senza il segreto 403, tranne la GET delle pagine di salute che chiama Railway")
    void requiredRefusesWhoBypassesCloudflare() throws Exception {
        OriginGate gate = new OriginGate(SECRET, true);

        Seen direct = run(gate, request("GET", "/dashboard"));
        assertThat(direct.status()).isEqualTo(403);
        assertThat(direct.reached()).as("nessun filtro dopo la vede").isFalse();
        assertThat(run(gate, throughCloudflare("sbagliato", "198.51.100.7")).status()).isEqualTo(403);
        assertThat(run(gate, request("POST", "/login")).status()).isEqualTo(403);

        assertThat(run(gate, request("GET", "/actuator/health/readiness")).reached()).isTrue();
        assertThat(run(gate, request("GET", "/actuator/health")).reached()).isTrue();
        assertThat(run(gate, request("POST", "/actuator/health")).status()).as("solo la GET").isEqualTo(403);
        assertThat(run(gate, request("GET", "/actuator/health/../env")).status()).isEqualTo(403);

        assertThat(run(gate, throughCloudflare(SECRET, "198.51.100.7")).ip()).isEqualTo("198.51.100.7");
    }

    @Test
    @DisplayName("obbligatoria senza un segreto non parte: sarebbe un 403 per tutti")
    void requiredWithoutASecretDoesNotStart() {
        assertThatThrownBy(() -> new OriginGate(" ", true)).isInstanceOf(IllegalStateException.class);
    }

    /**
     * Il caso per cui la porta esiste: sei atleti diversi dietro Cloudflare, tutti con lo stesso ultimo passaggio. Senza
     * la porta il limite dell'accesso li conta come uno solo, e il sesto prende 429 per colpa degli altri cinque.
     */
    @Test
    @DisplayName("sei atleti dietro Cloudflare non si rubano il limite dell'accesso; sei tentativi da uno solo sì")
    void sixAthletesBehindCloudflareAreSixNetworks() throws Exception {
        List<Integer> sixAthletes = new ArrayList<>();
        // Cinque per rete: dalla stessa rete, il sesto tentativo sarebbe un 429.
        LoginThrottleFilter throttle = new LoginThrottleFilter(new RateLimiter(), new ClientIpResolver(), 5, 5);
        OriginGate gate = new OriginGate(SECRET, true);
        for (int i = 1; i <= 6; i++) {
            sixAthletes.add(login(gate, throttle, "198.51.100." + i));
        }
        assertThat(sixAthletes).doesNotContain(429);

        List<Integer> oneAthlete = new ArrayList<>();
        LoginThrottleFilter another = new LoginThrottleFilter(new RateLimiter(), new ClientIpResolver(), 5, 30);
        for (int i = 1; i <= 6; i++) {
            oneAthlete.add(login(gate, another, "203.0.113.9"));
        }
        assertThat(oneAthlete.get(5)).isEqualTo(429);
    }

    private static int login(OriginGate gate, LoginThrottleFilter throttle, String athlete) throws Exception {
        MockHttpServletRequest request = request("POST", "/login");
        request.addHeader(OriginGate.ORIGIN_HEADER, SECRET);
        request.addHeader(OriginGate.CF_CONNECTING_IP, athlete);
        request.setParameter("username", "atleta" + athlete + "@example.com");
        request.setParameter("password", "x");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new MockFilterChain(new HttpServlet() { }, gate, new ForwardedHeaderHygieneFilter(), new ForwardedHeaderFilter(),
                throttle).doFilter(request, response);
        return response.getStatus();
    }
}
