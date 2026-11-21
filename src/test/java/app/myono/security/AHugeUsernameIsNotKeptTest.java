package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

/**
 * Quello che si scrive nel campo email del login non resta in memoria.
 *
 * <p><b>Scan S-087.</b> Le chiavi del limitatore erano lo username intero, e Tomcat accetta moduli
 * fino a 2 MB: un tentativo rifiutato con 429 lasciava comunque due chiavi grandi quanto lo username,
 * per due ore. Misurato: sessanta tentativi con uno username da 1 MB tenevano 120 MB, e circa trecento
 * da 2 MB esaurivano l'heap e spegnevano il processo, senza bisogno di un account. La prova guarda le
 * chiavi che il limitatore vero riceve, perché è la loro lunghezza la proprietà che conta.
 */
class AHugeUsernameIsNotKeptTest {

    private static final int MEGABYTE = 1_000_000;

    @Test
    @DisplayName("le chiavi del limitatore hanno la stessa lunghezza qualunque username arrivi")
    void theKeysDoNotGrowWithWhatWasTyped() throws Exception {
        List<String> keys = new ArrayList<>();
        RateLimiter recording = new RateLimiter() {
            @Override
            public Answer consume(String key, long capacity, Duration window) {
                keys.add(key);
                return super.consume(key, capacity, window);
            }
        };
        LoginThrottleFilter throttle = new LoginThrottleFilter(recording, new ClientIpResolver(), 5, 30, new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));

        attempt(throttle, "a".repeat(MEGABYTE) + "@example.com");
        attempt(throttle, "mario@example.com");

        assertThat(keys).as("quattro secchi a tentativo: rete, /48, rete e account, account").hasSize(8)
                .allSatisfy(key -> assertThat(key.length())
                        .as(key.substring(0, Math.min(key.length(), 40))).isLessThan(100));
    }

    @Test
    @DisplayName("lo stesso indirizzo, scritto in un altro modo, è ancora lo stesso account")
    void theSameAddressStillCountsOnce() throws Exception {
        LoginThrottleFilter throttle = new LoginThrottleFilter(new RateLimiter(), new ClientIpResolver(), 5, 30, new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));
        List<Integer> statuses = new ArrayList<>();

        for (int i = 0; i < 6; i++) {
            statuses.add(attempt(throttle, i % 2 == 0 ? "Mario@Example.com " : "mario@example.com"));
        }

        assertThat(statuses.subList(0, 5)).doesNotContain(429);
        assertThat(statuses.get(5)).isEqualTo(429);
    }

    private static int attempt(LoginThrottleFilter throttle, String username) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setServletPath("/login");
        request.setRemoteAddr("203.0.113.50");
        request.setParameter("username", username);
        request.setParameter("password", "x");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new MockFilterChain(new jakarta.servlet.http.HttpServlet() {}, throttle).doFilter(request, response);
        return response.getStatus();
    }
}
