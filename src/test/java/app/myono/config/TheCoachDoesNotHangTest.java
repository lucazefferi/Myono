package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpClient;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Il client con cui si chiama il modello ha un timeout, e prima non ce l'aveva.
 *
 * <p>Audit di sicurezza di settembre 2026, A-4. Il client di una fonte esterna aveva connect e read timeout
 * espliciti fin dall'inizio; quello di OpenAI lo costruiva Spring AI sul {@code RestClient.Builder}
 * di Boot, che non ne imposta nessuno. Una connessione accettata e mai risposta bloccava
 * {@code call()} per sempre, il {@code finally} che rilascia il permesso non arrivava mai, e venti
 * di quelle bastavano perché ogni funzione AI rispondesse «occupato» fino al riavvio.
 *
 * <p>Dal 18/10 (Spring AI 2) le strade sono due: l'SDK di OpenAI, con i limiti nell'interceptor che il customizer
 * mette sul suo client ({@link ModelCallLimits}), e il nostro client della Responses API. Letto dagli oggetti veri, non
 * dal sorgente: il valore che conta è quello che il client usa. Che l'attesa finisca davvero lo prova
 * {@code AHungProviderIsNotAskedTwiceTest}, contro un fornitore appeso.
 */
class TheCoachDoesNotHangTest {

    @Test
    @DisplayName("il client dell'SDK ha i limiti: cinque secondi di connessione, sessanta di lettura")
    void theSdkClientHasBothTimeouts() {
        SpringAiOpenAiHttpClient.Builder builder = SpringAiOpenAiHttpClient.builder();
        new AiConfig().aiHttpLimits(new SpringAiRetryProperties()).customize(builder);

        ModelCallLimits limits = builder.build().getOkHttpClient().interceptors().stream()
                .filter(ModelCallLimits.class::isInstance).map(ModelCallLimits.class::cast).findFirst().orElseThrow();
        assertThat(ReflectionTestUtils.getField(limits, "connect")).isEqualTo(AiConfig.CONNECT_TIMEOUT);
        assertThat(ReflectionTestUtils.getField(limits, "read")).isEqualTo(AiConfig.READ_TIMEOUT);
    }

    @Test
    @DisplayName("la fabbrica delle richieste della Responses API ha connect e read timeout")
    void theResponsesFactoryHasBothTimeouts() {
        JdkClientHttpRequestFactory factory = AiConfig.aiRequestFactory(AiConfig.REASONING_READ_TIMEOUT);

        Object read = ReflectionTestUtils.getField(factory, "readTimeout");
        assertThat(read).as("read timeout impostato").isEqualTo(AiConfig.REASONING_READ_TIMEOUT);

        HttpClient client = (HttpClient) ReflectionTestUtils.getField(factory, "httpClient");
        assertThat(client.connectTimeout())
                .as("connect timeout impostato sull'HttpClient, l'unico posto dove sta")
                .contains(AiConfig.CONNECT_TIMEOUT);
    }

    /** I numeri: abbastanza per la risposta più lunga, non abbastanza da tenere un permesso un'ora. */
    @Test
    @DisplayName("sessanta secondi di lettura e cinque di connessione, non di piu'")
    void theNumbersAreBounded() {
        assertThat(AiConfig.READ_TIMEOUT).isLessThanOrEqualTo(Duration.ofSeconds(60));
        assertThat(AiConfig.REASONING_READ_TIMEOUT).isLessThanOrEqualTo(Duration.ofSeconds(120));
        assertThat(AiConfig.CONNECT_TIMEOUT).isLessThanOrEqualTo(Duration.ofSeconds(5));
    }
}
