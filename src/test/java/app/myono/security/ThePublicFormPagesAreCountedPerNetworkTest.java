package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

/**
 * Le pagine di accesso e di registrazione si contano per rete, e per /48 accanto.
 *
 * <p><b>Scan S-202</b>, quando il gettone CSRF stava nella sessione: disegnare il modulo ne apriva una, e mille GET a
 * {@code /login} erano mille sessioni per trenta minuti. Dal 14/11 il gettone sta in un cookie ({@code FormTokens}) e
 * chi non è entrato non ha sessioni; il conto resta sul lavoro di disegnare la pagina, oltre
 * {@link LoginThrottleFilter#PAGE_VIEWS_PER_MINUTE} al minuto per rete un 429 scritto dal filtro, prima del modulo. Non
 * conta più «solo senza sessione»: nessuno sconosciuto ne ha una.
 */
class ThePublicFormPagesAreCountedPerNetworkTest {

    private FilterChain chain;
    private LoginThrottleFilter filter;

    @BeforeEach
    void setUp() {
        chain = mock(FilterChain.class);
        filter = from("203.0.113.7", new RateLimiter());
    }

    private static LoginThrottleFilter from(String address, RateLimiter limiter) {
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn(address);
        return new LoginThrottleFilter(limiter, ips, 5, 10, new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));
    }

    private static MockHttpServletRequest visit(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        return request;
    }

    @Test
    @DisplayName("oltre il limite per rete, un 429 prima del modulo; HEAD si conta come GET")
    void tooManyVisitsFromOneNetworkAreRefused() throws Exception {
        for (int i = 0; i < LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE; i++) {
            filter.doFilter(visit(i % 3 == 0 ? "HEAD" : "GET", i % 2 == 0 ? "/login" : "/register"),
                    new MockHttpServletResponse(), chain);
        }
        verify(chain, times(LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE)).doFilter(any(), any());

        MockHttpServletRequest onceMore = visit("GET", "/login");
        MockHttpServletResponse refused = new MockHttpServletResponse();
        filter.doFilter(onceMore, refused, chain);

        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getHeader("Retry-After")).isEqualTo("60");
        assertThat(onceMore.getSession(false)).as("nessuna sessione aperta per il rifiuto").isNull();
        verify(chain, times(LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE)).doFilter(any(), any());
    }

    /** Le /64 di uno stesso /48 hanno anche un secchio insieme: con un tunnel un /48 è 65.536 reti. */
    @Test
    @DisplayName("da tante /64 di uno stesso /48: al più PAGE_VIEWS_PER_SITE visite al minuto in tutto")
    void aSiteIsCountedAcrossItsNetworks() throws Exception {
        RateLimiter limiter = new RateLimiter();
        int drawn = 0;
        for (int network = 0; network < 10; network++) {
            LoginThrottleFilter onThisNetwork = from("2001:db8:9:" + Integer.toHexString(network) + "::1", limiter);
            for (int i = 0; i < LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE / 2; i++) {
                MockHttpServletResponse response = new MockHttpServletResponse();
                onThisNetwork.doFilter(visit("GET", "/register"), response, chain);
                if (response.getStatus() == 200) {
                    drawn++;
                }
            }
        }
        assertThat(drawn).isEqualTo(LoginThrottleFilter.PAGE_VIEWS_PER_SITE);
    }

    @Test
    @DisplayName("le altre pagine non passano da questo conto")
    void otherPagesAreNotCounted() throws Exception {
        for (int i = 0; i < LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE * 2; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(visit("GET", "/privacy"), response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }
}
