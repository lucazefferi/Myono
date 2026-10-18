package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.web.client.ResourceAccessException;

/**
 * Un fornitore che non risponde si aspetta una volta, non due.
 *
 * <p><b>Scan S-134.</b> Il ritentativo di Spring AI ripartiva anche sul timeout di lettura: una
 * chiamata a un fornitore bloccato teneva il posto di concorrenza e l'atleta per 121 secondi invece
 * di 60, misurati. Il timeout si lascia com'è; si ritentano ancora gli errori che un secondo
 * tentativo può risolvere - un 503, una connessione rifiutata.
 *
 * <p>Su tutte e due le strade dal 18/10 (Spring AI 2): quella dell'SDK di OpenAI, con un server finto che non risponde
 * ({@link ModelCallLimits}), e la nostra della Responses API ({@link AiConfig#modelRetries}).
 */
class AHungProviderIsNotAskedTwiceTest {

    private final SpringAiRetryProperties properties = properties();
    private final FakeProvider provider = new FakeProvider();

    private static SpringAiRetryProperties properties() {
        SpringAiRetryProperties properties = new SpringAiRetryProperties();
        properties.setMaxAttempts(2);
        properties.getBackoff().setInitialInterval(Duration.ofMillis(1));
        properties.getBackoff().setMaxInterval(Duration.ofMillis(2));
        return properties;
    }

    @AfterEach
    void stop() {
        provider.close();
    }

    /** Il modello dall'SDK, con i limiti veri ma un'attesa di lettura da prova. */
    private OpenAiChatModel model() {
        ModelCallLimits limits = AiConfig.modelCallLimits(properties, Duration.ofMillis(300));
        return provider.model("gpt-4.1-mini", builder -> builder.interceptor(limits));
    }

    @Test
    @DisplayName("l'SDK: un fornitore appeso si chiede una volta, e l'attesa finisce alla lettura")
    void theSdkDoesNotAskAHungProviderTwice() {
        provider.completions(round -> new FakeProvider.Reply(200, FakeProvider.completion("tardi"), Duration.ofSeconds(3)));
        long started = System.nanoTime();

        assertThatThrownBy(() -> model().call(new Prompt("x"))).isInstanceOf(RuntimeException.class);

        assertThat(provider.completionsAsked()).hasSize(1);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    @DisplayName("l'SDK: un 503 si ritenta una volta, e la seconda risposta arriva")
    void theSdkRetriesAProviderErrorOnce() {
        provider.completions(round -> round == 1
                ? new FakeProvider.Reply(503, "{\"error\":{\"message\":\"busy\"}}", Duration.ZERO)
                : FakeProvider.Reply.ok(FakeProvider.completion("eccomi")));

        assertThat(model().call(new Prompt("x")).getResult().getOutput().getText()).isEqualTo("eccomi");
        assertThat(provider.completionsAsked()).hasSize(2);
    }

    @Test
    @DisplayName("l'SDK: un collegamento scaduto o rifiutato vale un altro tentativo, una lettura scaduta no")
    void whatOkHttpSays() {
        assertThat(AiConfig.worthAnotherTry(new SocketTimeoutException("timeout"))).isFalse();
        assertThat(AiConfig.worthAnotherTry(new SocketTimeoutException("Read timed out"))).isFalse();
        assertThat(AiConfig.worthAnotherTry(new SocketTimeoutException("Connect timed out"))).isTrue();
        assertThat(AiConfig.worthAnotherTry(new ConnectException("Failed to connect to /127.0.0.1:1"))).isTrue();
    }

    private int attemptsUntil(RuntimeException failure) {
        RetryTemplate retries = AiConfig.modelRetries(properties);
        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> retries.invoke(() -> {
            attempts.incrementAndGet();
            throw failure;
        })).isSameAs(failure);
        return attempts.get();
    }

    @Test
    @DisplayName("la Responses API: un timeout di lettura non si ritenta")
    void aReadTimeoutIsNotRetried() {
        assertThat(attemptsUntil(new ResourceAccessException("I/O error on POST request",
                new HttpTimeoutException("request timed out")))).isEqualTo(1);
    }

    @Test
    @DisplayName("la Responses API: un errore passeggero del fornitore e una connessione rifiutata si ritentano una volta")
    void aTransientFailureIsRetriedOnce() {
        assertThat(attemptsUntil(new TransientAiException("503 Service Unavailable"))).isEqualTo(2);
        assertThat(attemptsUntil(new ResourceAccessException("I/O error on POST request",
                new ConnectException("Connection refused")))).isEqualTo(2);
    }
}
