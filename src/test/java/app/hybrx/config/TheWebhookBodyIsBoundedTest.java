package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;

/** Il corpo del webhook ha un tetto prima che qualcuno lo legga (audit di settembre 2026, M-5). */
class TheWebhookBodyIsBoundedTest {

    private final WebhookBodyLimitFilter filter = new WebhookBodyLimitFilter();

    private static MockHttpServletRequest post(int bytes) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/webhooks/strava");
        request.setRequestURI("/webhooks/strava");
        request.setContent(new byte[bytes]);
        return request;
    }

    @Test
    @DisplayName("un corpo oltre otto kilobyte riceve 413 senza raggiungere il controller")
    void anOversizedBodyIsRefused() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(post((int) WebhookBodyLimitFilter.MAX_BODY_BYTES + 1), response, chain);

        assertThat(response.getStatus()).isEqualTo(413);
        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("un evento di Strava, poche centinaia di byte, passa")
    void aNormalEventPasses() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(post(300), response, chain);

        verify(chain).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    /**
     * Scan S-012: il percorso scritto con una lettera codificata arriva allo stesso controller.
     *
     * <p>Il filtro confrontava {@code getRequestURI()}, che è il percorso grezzo, mentre il mapping del
     * filtro, Spring Security e Spring MVC lavorano su quello decodificato: {@code /webhooks/%73trava}
     * raggiungeva il controller senza nessun tetto, e tre richieste da 228 MB spegnevano il processo.
     */
    @Test
    @DisplayName("un percorso codificato che porta allo stesso controller ha lo stesso tetto")
    void anEncodedPathIsStillBounded() throws Exception {
        MockHttpServletRequest encoded = post((int) WebhookBodyLimitFilter.MAX_BODY_BYTES + 1);
        encoded.setRequestURI("/webhooks/%73trava");
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(encoded, response, chain);

        assertThat(response.getStatus()).isEqualTo(413);
        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("le altre strade non vengono toccate")
    void otherPathsAreNotFiltered() {
        MockHttpServletRequest elsewhere = new MockHttpServletRequest("POST", "/chat/ask");
        elsewhere.setRequestURI("/chat/ask");
        assertThat(filter.shouldNotFilter(elsewhere)).isTrue();
        assertThat(filter.shouldNotFilter(post(10))).isFalse();
    }
}
