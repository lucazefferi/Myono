package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.exception.ServerBusyException;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;

/**
 * Il filtro dell'accesso dopo il 14/11: il rifiuto del posto del BCrypt non è un tentativo, le righe {@code SECURITY}
 * dei rifiuti hanno un tetto, e un /48 conta tutte le sue reti insieme.
 *
 * <p>Sul filtro vero, con il limitatore vero: un {@code RateLimiter} finto direbbe quello che gli si chiede, e la
 * restituzione dei gettoni o la prima riga della finestra sono proprio quello che va guardato.
 */
class ABusySignInIsNotAnAttemptTest {

    private final Logger security = (Logger) LoggerFactory.getLogger("SECURITY");
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

    @AfterEach
    void detach() {
        security.detachAppender(lines);
    }

    /**
     * Prima: il calcolo che non trovava il posto - o che non partiva perché la stessa rete ne aveva già uno in fila -
     * usciva dal filtro dell'accesso come un'eccezione qualunque, un 500, e il tentativo restava contato sull'account.
     * Chi teneva occupato il posto toglieva a un atleta i suoi tentativi senza averne fatto uno.
     */
    @Test
    @DisplayName("il posto occupato: 503 con Retry-After e la frase, e i tentativi dell'account restano tutti")
    void aBusySlotIsAnsweredAndGivesTheTokensBack() throws Exception {
        RateLimiter limiter = new RateLimiter();
        LoginThrottleFilter filter = filter(limiter, "203.0.113.7");
        FilterChain busy = (request, response) -> {
            throw new ServerBusyException("no free slot");
        };

        for (int i = 0; i < LoginThrottleFilter.PER_ACCOUNT * 2; i++) {
            MockHttpServletRequest request = signIn("atleta@example.com");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, busy);
            assertThat(response.getStatus()).as("il tentativo %d", i).isEqualTo(503);
            assertThat(response.getHeader("Retry-After")).isEqualTo("5");
            assertThat(response.getForwardedUrl()).isEqualTo(FailedLoginHandler.REFUSED_VIEW);
            assertThat(request.getAttribute(FailedLoginHandler.NOTICE)).isEqualTo(ServerBusyException.SENTENCE);
            assertThat(request.getSession(false)).isNull();
        }

        // Quaranta rifiuti del posto, e la password di questo account si prova ancora: i secchi non si sono mossi.
        AtomicReference<Boolean> checked = new AtomicReference<>(false);
        MockHttpServletResponse after = new MockHttpServletResponse();
        filter.doFilter(signIn("atleta@example.com"), after, (request, response) -> checked.set(true));
        assertThat(checked.get()).as("il tentativo vero arriva alla password").isTrue();
        assertThat(after.getStatus()).isEqualTo(200);
    }

    /**
     * Prima: una riga {@code WARN} per ogni tentativo rifiutato, e un rifiuto non costa niente a chi lo manda - mille
     * al secondo erano mille righe al secondo. Ora la prima di ogni secchio nella sua finestra, e basta.
     */
    @Test
    @DisplayName("cento tentativi oltre il limite: una riga SECURITY per secchio, non cento")
    void aFloodOfRefusalsWritesOneLine() throws Exception {
        lines.start();
        security.addAppender(lines);
        LoginThrottleFilter filter = filter(new RateLimiter(), "203.0.113.8");
        FilterChain wrongPassword = (request, response) -> { };

        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(signIn("atleta@example.com"), response, wrongPassword);
            statuses.add(response.getStatus());
        }

        assertThat(statuses).contains(429);
        assertThat(lines.list.stream().map(ILoggingEvent::getFormattedMessage)
                .filter(line -> line.startsWith("Login rate limit exceeded")).toList())
                .as("una riga per il primo rifiuto di ogni secchio nella finestra: quattro secchi")
                .hasSizeBetween(1, 4);
    }

    /**
     * Un tunnel IPv6 dà un /48 a chiunque, e sono 65.536 reti /64: contate una per una, ognuna aveva i suoi dieci
     * tentativi al minuto. Ora il /48 ne ha {@link LoginThrottleFilter#PER_SITE} in tutto.
     */
    @Test
    @DisplayName("da tante /64 di uno stesso /48: al più PER_SITE tentativi al minuto in tutto")
    void aSiteIsCountedAcrossItsNetworks() throws Exception {
        RateLimiter limiter = new RateLimiter();
        int passed = 0;
        for (int network = 0; network < 20; network++) {
            // Venti /64 diverse dentro 2001:db8:7::/48, tre tentativi l'una, ognuna sotto il suo limite.
            LoginThrottleFilter filter = filter(limiter, "2001:db8:7:" + Integer.toHexString(network) + "::1");
            for (int attempt = 0; attempt < 3; attempt++) {
                MockHttpServletResponse response = new MockHttpServletResponse();
                filter.doFilter(signIn("utente" + network + "-" + attempt + "@example.com"), response,
                        (request, answer) -> { });
                if (response.getStatus() == 200) {
                    passed++;
                }
            }
        }
        assertThat(passed).isEqualTo(LoginThrottleFilter.PER_SITE);
    }

    private static LoginThrottleFilter filter(RateLimiter limiter, String address) {
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn(address);
        return new LoginThrottleFilter(limiter, ips, 5, 10, new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));
    }

    private static MockHttpServletRequest signIn(String email) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setParameter("username", email);
        request.setParameter("password", "una password");
        return request;
    }
}
