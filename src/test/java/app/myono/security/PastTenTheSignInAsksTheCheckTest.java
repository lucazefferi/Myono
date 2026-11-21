package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

import jakarta.servlet.FilterChain;

/**
 * Gli accessi di una rete in un quarto d'ora (21/11, come il pannello di Fedelix): i primi dieci passano come sempre;
 * dall'undicesimo senza un gettone che Cloudflare conferma la password non si guarda; oltre il trentesimo la rete aspetta il
 * quarto d'ora. I limiti al minuto qui lasciano passare tutto (un limitatore finto), così si vede il quarto d'ora da solo.
 */
class PastTenTheSignInAsksTheCheckTest {

    private final Turnstile turnstile = mock(Turnstile.class);
    private final AtomicInteger checked = new AtomicInteger();
    private final LoginThrottleFilter filter;

    PastTenTheSignInAsksTheCheckTest() {
        RateLimiter minutes = mock(RateLimiter.class);
        when(minutes.consume(anyString(), anyLong(), any())).thenReturn(RateLimiter.Answer.ALLOWED);
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.7");
        when(turnstile.enabled()).thenReturn(true);
        when(turnstile.siteKey()).thenReturn("chiave-pubblica-di-prova");
        filter = new LoginThrottleFilter(minutes, ips, 5, 10, new SignInCheck(new RateLimiter(), turnstile));
    }

    @Test
    @DisplayName("i primi dieci passano senza chiedere niente a Cloudflare; l'undicesimo senza gettone buono non arriva alla password")
    void theEleventhNeedsTheCheck() throws Exception {
        when(turnstile.check(any(), any())).thenReturn(Turnstile.Result.REFUSED);
        for (int attempt = 1; attempt <= SignInCheck.FREE; attempt++) {
            assertThat(send(null).getStatus()).as("tentativo " + attempt).isEqualTo(200);
        }
        verify(turnstile, never()).check(any(), any());
        assertThat(checked).hasValue(SignInCheck.FREE);

        MockHttpServletResponse eleventh = send(null);

        assertThat(eleventh.getStatus()).isEqualTo(400);
        assertThat(eleventh.getForwardedUrl()).isEqualTo(FailedLoginHandler.REFUSED_VIEW);
        assertThat(checked).as("la password non si è guardata").hasValue(SignInCheck.FREE);
    }

    @Test
    @DisplayName("con il gettone che Cloudflare conferma si entra fino al trentesimo; il trentunesimo aspetta il quarto d'ora")
    void pastThirtyTheNetworkWaits() throws Exception {
        when(turnstile.check(any(), any())).thenReturn(Turnstile.Result.PASSED);
        for (int attempt = 1; attempt <= SignInCheck.MOST; attempt++) {
            assertThat(send("gettone").getStatus()).as("tentativo " + attempt).isEqualTo(200);
        }
        assertThat(checked).hasValue(SignInCheck.MOST);

        MockHttpServletRequest request = signIn("gettone");
        MockHttpServletResponse waits = new MockHttpServletResponse();
        filter.doFilter(request, waits, countingChain());

        assertThat(waits.getStatus()).isEqualTo(429);
        assertThat(waits.getHeader("Retry-After")).isEqualTo("900");
        assertThat(request.getAttribute(LoginThrottleFilter.THROTTLED_NOTICE)).isEqualTo("login.throttled.quarter");
        assertThat(checked).hasValue(SignInCheck.MOST);
    }

    @Test
    @DisplayName("la pagina mostra il widget dall'invio che lo deve portare, l'undicesimo")
    void thePageAsksWhenTheFilterWill() throws Exception {
        SignInCheck check = new SignInCheck(new RateLimiter(), turnstile);
        String network = ClientIpResolver.networkOf("203.0.113.7");
        for (int attempt = 1; attempt <= SignInCheck.FREE; attempt++) {
            assertThat(check.siteKeyFor(network)).as("prima del tentativo " + attempt).isEmpty();
            check.count(network);
        }
        assertThat(check.siteKeyFor(network)).isEqualTo("chiave-pubblica-di-prova");
    }

    @Test
    @DisplayName("spenta, il gradino di mezzo non c'è: niente widget e niente domanda a Cloudflare, restano i trenta")
    void offThereIsNoMiddleStep() throws Exception {
        when(turnstile.enabled()).thenReturn(false);
        for (int attempt = 1; attempt <= SignInCheck.MOST; attempt++) {
            assertThat(send(null).getStatus()).as("tentativo " + attempt).isEqualTo(200);
        }
        verify(turnstile, never()).check(any(), any());
        assertThat(send(null).getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("un accesso riuscito restituisce il suo posto: trenta atleti dalla stessa rete non sono trenta tentativi")
    void aSignInThatWorkedGivesItsPlaceBack() throws Exception {
        for (int athlete = 1; athlete <= SignInCheck.MOST + 5; athlete++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(signIn(null), response, (request, answer) -> {
                checked.incrementAndGet();
                ((jakarta.servlet.http.HttpServletResponse) answer).sendRedirect("/dashboard");
            });
            assertThat(response.getStatus()).as("atleta " + athlete).isEqualTo(302);
        }
        verify(turnstile, never()).check(any(), any());
    }

    @Test
    @DisplayName("una raffica fermata dal limite al minuto non spende il quarto d'ora")
    void aBurstTheMinuteStopsIsNotCountedInTheQuarter() throws Exception {
        RateLimiter minutes = mock(RateLimiter.class);
        when(minutes.consume(anyString(), anyLong(), any())).thenReturn(RateLimiter.Answer.REFUSED);
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.7");
        RateLimiter quarters = new RateLimiter();
        LoginThrottleFilter burst = new LoginThrottleFilter(minutes, ips, 5, 10, new SignInCheck(quarters, turnstile));
        for (int attempt = 1; attempt <= SignInCheck.MOST + 5; attempt++) {
            MockHttpServletRequest request = signIn(null);
            MockHttpServletResponse response = new MockHttpServletResponse();
            burst.doFilter(request, response, countingChain());
            assertThat(response.getStatus()).isEqualTo(429);
            assertThat(request.getAttribute(LoginThrottleFilter.THROTTLED_NOTICE)).as("il minuto, non il quarto d'ora")
                    .isNull();
        }
        assertThat(new SignInCheck(quarters, turnstile).siteKeyFor(ClientIpResolver.networkOf("203.0.113.7")))
                .as("nessun tentativo è arrivato alla password, e la verifica non si chiede").isEmpty();
    }

    private MockHttpServletResponse send(String token) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(signIn(token), response, countingChain());
        return response;
    }

    private FilterChain countingChain() {
        return (request, response) -> checked.incrementAndGet();
    }

    private static MockHttpServletRequest signIn(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setParameter("username", "atleta@example.test");
        request.setParameter("password", "una password");
        if (token != null) {
            request.setParameter(Turnstile.FIELD, token);
        }
        return request;
    }
}
