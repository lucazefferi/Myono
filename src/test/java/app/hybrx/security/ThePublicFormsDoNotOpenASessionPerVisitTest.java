package app.hybrx.security;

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
import org.springframework.mock.web.MockHttpSession;

import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;

/**
 * Le pagine di accesso e di registrazione non aprono una sessione a ogni visita, senza limite.
 *
 * <p><b>Scan S-202.</b> Il token CSRF dei due moduli vive in sessione - e ci resta, deciso da Luca il
 * 24/09 (<i>«lascialo in sessione»</i>) - quindi disegnare il modulo crea una sessione: mille GET a
 * {@code /login} erano mille sessioni in più e 2,5 MB, per trenta minuti. Adesso le visite senza
 * sessione alle due pagine si contano per rete, come ogni limite degli sconosciuti; oltre
 * {@link LoginThrottleFilter#PAGE_VIEWS_PER_MINUTE} al minuto la risposta è un 429 scritto dal filtro,
 * prima del modulo, e quindi senza sessione. Chi una sessione ce l'ha già non si conta: ricaricare la
 * pagina non costa niente a nessuno.
 */
class ThePublicFormsDoNotOpenASessionPerVisitTest {

    private FilterChain chain;
    private LoginThrottleFilter filter;

    @BeforeEach
    void setUp() {
        chain = mock(FilterChain.class);
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.7");
        filter = new LoginThrottleFilter(new RateLimiter(), ips, 5, 30);
    }

    private static MockHttpServletRequest visit(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRequestURI(path);
        return request;
    }

    @Test
    @DisplayName("oltre il limite per rete, un 429 prima del modulo, e nessuna sessione")
    void tooManyVisitsFromOneNetworkAreRefused() throws Exception {
        for (int i = 0; i < LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE; i++) {
            filter.doFilter(visit(i % 2 == 0 ? "/login" : "/register"), new MockHttpServletResponse(), chain);
        }
        verify(chain, times(LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE)).doFilter(any(), any());

        MockHttpServletRequest onceMore = visit("/login");
        MockHttpServletResponse refused = new MockHttpServletResponse();
        filter.doFilter(onceMore, refused, chain);

        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getHeader("Retry-After")).isEqualTo("60");
        assertThat(onceMore.getSession(false)).as("nessuna sessione aperta per il rifiuto").isNull();
        verify(chain, times(LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE)).doFilter(any(), any());
    }

    @Test
    @DisplayName("chi ha già una sessione ricarica la pagina quanto vuole")
    void aVisitorWithASessionIsNotCounted() throws Exception {
        MockHttpSession session = new MockHttpSession();
        for (int i = 0; i < LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE * 2; i++) {
            MockHttpServletRequest reload = visit("/login");
            reload.setSession(session);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(reload, response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("le altre pagine non passano da questo conto")
    void otherPagesAreNotCounted() throws Exception {
        for (int i = 0; i < LoginThrottleFilter.PAGE_VIEWS_PER_MINUTE * 2; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(visit("/privacy"), response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }
}
