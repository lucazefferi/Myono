package app.hybrx.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un limite di un giorno dura un giorno, anche con un pomeriggio di silenzio in mezzo.
 *
 * <p>Scan S-089, riaperta al giro 3. La chat ha 300 messaggi al giorno per atleta, e il limitatore
 * dimenticava ogni secchio dopo due ore senza richieste: uno script ne mandava 300, aspettava due ore
 * e ne mandava altri 300, circa 3.600 al giorno invece di 300. Era l'unico limite con una finestra più
 * lunga di quelle due ore, e un secchio dimenticato torna pieno.
 *
 * <p>L'orologio della cache è nelle mani della prova; quello del secchio no, quindi il secchio non si
 * riempie da solo mentre qui passano le ore: se torna pieno, è perché è stato dimenticato.
 */
class ADailyLimitLastsTheDayTest {

    private static final String KEY = "chat:user:olga";
    private static final Duration DAY = Duration.ofDays(1);

    @Test
    @DisplayName("trecento messaggi, tre ore di silenzio: il giorno è ancora pieno, e il giorno dopo no")
    void aQuietAfternoonDoesNotRefillTheDay() {
        AtomicLong nanos = new AtomicLong();
        RateLimiter limiter = new RateLimiter(1_000, nanos::get);
        for (int i = 0; i < 300; i++) {
            assertThat(limiter.tryConsume(KEY, 300, DAY)).isTrue();
        }
        assertThat(limiter.tryConsume(KEY, 300, DAY)).isFalse();

        nanos.addAndGet(Duration.ofHours(3).toNanos());
        assertThat(limiter.tryConsume(KEY, 300, DAY))
                .as("tre ore dopo, nello stesso giorno, il secchio è ancora vuoto")
                .isFalse();

        nanos.addAndGet(Duration.ofHours(25).toNanos());
        assertThat(limiter.tryConsume(KEY, 300, DAY))
                .as("passata la sua finestra il secchio si dimentica: la chiave non resta per sempre")
                .isTrue();
    }
}
