package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;

import app.myono.util.ClientIpResolver;
import app.myono.config.ForwardedHeaderHygieneFilter;
import app.myono.util.RateLimiter;

/**
 * Indovinare la password di un account da molti indirizzi non è più gratis.
 *
 * <p><b>Scan S-025.</b> I secchi erano due, per indirizzo e per indirizzo più email: chi aveva molti
 * indirizzi provava cinque password al minuto da ognuno contro lo stesso account, senza un tetto
 * complessivo; e un blocco IPv6 /64 sono miliardi di indirizzi. Con la catena vera: pulizia degli
 * header, filtro del framework, throttle con risolutore e limitatore veri.
 */
class ALoginIsLimitedPerAccountTest {

    private static MockHttpServletRequest login(String... forwardedForLines) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setServletPath("/login");
        request.setRemoteAddr("10.0.0.5");
        request.setParameter("username", "mario@example.com");
        request.setParameter("password", "x");
        for (String line : forwardedForLines) {
            request.addHeader("X-Forwarded-For", line);
        }
        return request;
    }

    private static int status(LoginThrottleFilter throttle, MockHttpServletRequest request)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new MockFilterChain(new jakarta.servlet.http.HttpServlet() {},
                new ForwardedHeaderHygieneFilter(), new ForwardedHeaderFilter(), throttle)
                .doFilter(request, response);
        return response.getStatus();
    }

    @Test
    @DisplayName("ventuno tentativi da ventuno indirizzi sullo stesso account: il ventunesimo è 429")
    void manyAddressesOneAccount() throws Exception {
        LoginThrottleFilter throttle = new LoginThrottleFilter(new RateLimiter(), new ClientIpResolver(), 5, 30, new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));
        List<Integer> statuses = new ArrayList<>();

        for (int i = 1; i <= LoginThrottleFilter.PER_ACCOUNT + 1; i++) {
            statuses.add(status(throttle, login("198.51.100." + i)));
        }

        assertThat(statuses.subList(0, LoginThrottleFilter.PER_ACCOUNT)).doesNotContain(429);
        assertThat(statuses.get(LoginThrottleFilter.PER_ACCOUNT)).isEqualTo(429);
    }

    @Test
    @DisplayName("sei indirizzi IPv6 della stessa /64 sono uno solo: il sesto è 429")
    void oneIpv6NetworkIsOneAddress() throws Exception {
        LoginThrottleFilter throttle = new LoginThrottleFilter(new RateLimiter(), new ClientIpResolver(), 5, 30, new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));
        List<Integer> statuses = new ArrayList<>();

        for (int i = 1; i <= 6; i++) {
            statuses.add(status(throttle, login("2001:db8:1:2::" + Integer.toHexString(i * 4099))));
        }

        assertThat(statuses.get(5)).isEqualTo(429);
    }

    @Test
    @DisplayName("con due righe di X-Forwarded-For conta l'ultima, quella del proxy, non la prima")
    void theEdgesLineWins() throws Exception {
        MockHttpServletRequest request = login("1.1.1.1", "203.0.113.7");
        String[] seen = new String[2];
        new MockFilterChain(new jakarta.servlet.http.HttpServlet() {},
                new ForwardedHeaderHygieneFilter(), new ForwardedHeaderFilter(),
                new org.springframework.web.filter.OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest r,
                            jakarta.servlet.http.HttpServletResponse s, jakarta.servlet.FilterChain c) {
                        seen[0] = new ClientIpResolver().resolve(r);
                    }
                }).doFilter(request, new MockHttpServletResponse());

        assertThat(seen[0]).isEqualTo("203.0.113.7");
    }

    @Test
    @DisplayName("X-Forwarded-Prefix non arriva a nessuno")
    void thePrefixIsHidden() throws Exception {
        MockHttpServletRequest request = login("203.0.113.7");
        request.addHeader("X-Forwarded-Prefix", "/;x");
        String[] seen = new String[1];
        new MockFilterChain(new jakarta.servlet.http.HttpServlet() {},
                new ForwardedHeaderHygieneFilter(),
                new org.springframework.web.filter.OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest r,
                            jakarta.servlet.http.HttpServletResponse s, jakarta.servlet.FilterChain c) {
                        seen[0] = r.getHeader("X-Forwarded-Prefix");
                    }
                }).doFilter(request, new MockHttpServletResponse());

        assertThat(seen[0]).isNull();
    }
}
