package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.ResourceAccessException;

/**
 * Un fornitore che non risponde si aspetta una volta, non due.
 *
 * <p><b>Scan S-134.</b> Il ritentativo di Spring AI ripartiva anche sul timeout di lettura: una
 * chiamata a un fornitore bloccato teneva il posto di concorrenza e l'atleta per 121 secondi invece
 * di 60, misurati. Il timeout si lascia com'è; si ritentano ancora gli errori che un secondo
 * tentativo può risolvere - un 503, una connessione rifiutata.
 */
class AHungProviderIsNotAskedTwiceTest {

    private final SpringAiRetryProperties properties = properties();

    private static SpringAiRetryProperties properties() {
        SpringAiRetryProperties properties = new SpringAiRetryProperties();
        properties.setMaxAttempts(2);
        properties.getBackoff().setInitialInterval(java.time.Duration.ofMillis(1));
        properties.getBackoff().setMaxInterval(java.time.Duration.ofMillis(2));
        return properties;
    }

    private int attemptsUntil(RuntimeException failure) {
        RetryTemplate retries = AiConfig.modelRetries(properties);
        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> retries.execute(context -> {
            attempts.incrementAndGet();
            throw failure;
        })).isSameAs(failure);
        return attempts.get();
    }

    @Test
    @DisplayName("un timeout di lettura non si ritenta")
    void aReadTimeoutIsNotRetried() {
        assertThat(attemptsUntil(new ResourceAccessException("I/O error on POST request",
                new HttpTimeoutException("request timed out")))).isEqualTo(1);
    }

    @Test
    @DisplayName("un errore passeggero del fornitore e una connessione rifiutata si ritentano una volta")
    void aTransientFailureIsRetriedOnce() {
        assertThat(attemptsUntil(new TransientAiException("503 Service Unavailable"))).isEqualTo(2);
        assertThat(attemptsUntil(new ResourceAccessException("I/O error on POST request",
                new ConnectException("Connection refused")))).isEqualTo(2);
    }
}
