package app.hybrx.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Scan S-055: un limite orario esaurito non torna pieno perche' qualcuno ha riempito la cache.
 *
 * <p>Tutti i limiti stavano in una cache sola, con un numero massimo di chiavi. Le richieste di
 * accesso rifiutate costano poco e ogni email nuova e' una chiave nuova: abbastanza di queste
 * cacciavano dalla cache un secchio orario gia' esaurito - le foto, la registrazione, il check-in -
 * che tornava pieno alla richiesta dopo. I limiti al minuto non ci guadagnano niente, quelli orari
 * si'. Qui la cache e' piccola apposta, per vedere la stessa cosa con meno chiavi.
 */
class AnHourlyLimitIsNotWashedOutTest {

    @Test
    @DisplayName("una piena di chiavi al minuto non svuota un limite orario esaurito")
    void aFloodOfMinuteKeysLeavesTheHourlyBucketSpent() {
        RateLimiter limiter = new RateLimiter(1_000);
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryConsume("register:ip:198.51.100.7", 3, Duration.ofHours(1))).isTrue();
        }
        assertThat(limiter.tryConsume("register:ip:198.51.100.7", 3, Duration.ofHours(1))).isFalse();

        for (int i = 0; i < 200_000; i++) {
            limiter.tryConsume("login:ip-email:203.0.113.0|guess" + i + "@example.com", 5,
                    Duration.ofMinutes(1));
        }

        assertThat(limiter.tryConsume("register:ip:198.51.100.7", 3, Duration.ofHours(1)))
                .as("il secchio orario esaurito e' ancora esaurito")
                .isFalse();
    }
}
