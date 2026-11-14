package app.myono.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il limitatore dice quale rifiuto è il primo della sua finestra, e restituisce un gettone preso per niente (14/11).
 *
 * <p>Una riga {@code SECURITY} per rifiuto era un modo di riempire il registro: chi scrive una riga per un rifiuto la
 * scrive solo per {@link RateLimiter.Answer#FIRST_REFUSAL}. E un accesso che il posto del BCrypt non ha controllato non
 * è un tentativo: {@link RateLimiter#giveBack} rimette il gettone.
 */
class ARefusalIsToldOncePerWindowTest {

    private static final Duration MINUTE = Duration.ofMinutes(1);

    @Test
    @DisplayName("il primo rifiuto della finestra si dice, gli altri no, e una finestra dopo di nuovo")
    void theFirstRefusalIsTold() {
        AtomicLong nanos = new AtomicLong();
        RateLimiter limiter = new RateLimiter(1_000, nanos::get);

        assertThat(limiter.consume("k", 2, MINUTE)).isEqualTo(RateLimiter.Answer.ALLOWED);
        assertThat(limiter.consume("k", 2, MINUTE)).isEqualTo(RateLimiter.Answer.ALLOWED);
        assertThat(limiter.consume("k", 2, MINUTE)).isEqualTo(RateLimiter.Answer.FIRST_REFUSAL);
        for (int i = 0; i < 50; i++) {
            assertThat(limiter.consume("k", 2, MINUTE)).isEqualTo(RateLimiter.Answer.REFUSED);
        }
        assertThat(limiter.consume("altra", 1, MINUTE)).as("un'altra chiave ha la sua finestra")
                .isEqualTo(RateLimiter.Answer.ALLOWED);

        // Una finestra dopo la riga scritta, il rifiuto si dice di nuovo (il secchio ha il suo orologio, quello vero, e qui
        // è ancora vuoto: conta solo quando la riga è stata scritta).
        nanos.addAndGet(MINUTE.toNanos() - 1);
        assertThat(limiter.consume("k", 2, MINUTE)).isEqualTo(RateLimiter.Answer.REFUSED);
        nanos.addAndGet(1);
        assertThat(limiter.consume("k", 2, MINUTE)).isEqualTo(RateLimiter.Answer.FIRST_REFUSAL);
        assertThat(limiter.consume("k", 2, MINUTE)).isEqualTo(RateLimiter.Answer.REFUSED);
    }

    @Test
    @DisplayName("un gettone restituito si può riusare, e non oltre la capienza")
    void aTokenGivenBackIsThereAgain() {
        RateLimiter limiter = new RateLimiter();
        assertThat(limiter.tryConsume("k", 1, MINUTE)).isTrue();
        limiter.giveBack("k", MINUTE);
        assertThat(limiter.tryConsume("k", 1, MINUTE)).isTrue();
        assertThat(limiter.tryConsume("k", 1, MINUTE)).isFalse();

        limiter.giveBack("pieno", MINUTE);
        assertThat(limiter.tryConsume("pieno", 1, MINUTE)).isTrue();
        limiter.giveBack("pieno", MINUTE);
        limiter.giveBack("pieno", MINUTE);
        assertThat(limiter.tryConsume("pieno", 1, MINUTE)).isTrue();
        assertThat(limiter.tryConsume("pieno", 1, MINUTE)).as("mai oltre la capienza").isFalse();
    }

    @Test
    @DisplayName("un IPv6 conta come il suo /48 accanto al /64; un IPv4 come sé stesso")
    void theSiteOfAnAddress() {
        assertThat(ClientIpResolver.siteOf("2001:db8:7:1::1")).isEqualTo(ClientIpResolver.siteOf("2001:db8:7:ffff::9"))
                .isEqualTo("20010db80007::/48");
        assertThat(ClientIpResolver.networkOf("2001:db8:7:1::1")).isNotEqualTo(ClientIpResolver.networkOf("2001:db8:7:2::1"));
        assertThat(ClientIpResolver.siteOf("2001:db8:8::1")).isNotEqualTo(ClientIpResolver.siteOf("2001:db8:7::1"));
        assertThat(ClientIpResolver.siteOf("203.0.113.7")).isEqualTo("203.0.113.7");
    }
}
