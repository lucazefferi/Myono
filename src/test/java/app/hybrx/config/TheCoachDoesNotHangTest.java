package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpClient;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Il client con cui si chiama il modello ha un timeout, e prima non ce l'aveva.
 *
 * <p>Audit di sicurezza di settembre 2026, A-4. Il client di Strava aveva connect e read timeout
 * espliciti fin dall'inizio; quello di OpenAI lo costruiva Spring AI sul {@code RestClient.Builder}
 * di Boot, che non ne imposta nessuno. Una connessione accettata e mai risposta bloccava
 * {@code call()} per sempre, il {@code finally} che rilascia il permesso non arrivava mai, e venti
 * di quelle bastavano perché ogni funzione AI rispondesse «occupato» fino al riavvio.
 *
 * <p>Letto dalla fabbrica vera, non dal sorgente: il valore che conta è quello che il client usa.
 */
class TheCoachDoesNotHangTest {

    @Test
    @DisplayName("la fabbrica delle richieste verso il modello ha connect e read timeout")
    void theFactoryHasBothTimeouts() {
        JdkClientHttpRequestFactory factory = AiConfig.aiRequestFactory();

        Object read = ReflectionTestUtils.getField(factory, "readTimeout");
        assertThat(read).as("read timeout impostato").isEqualTo(AiConfig.READ_TIMEOUT);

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
        assertThat(AiConfig.CONNECT_TIMEOUT).isLessThanOrEqualTo(Duration.ofSeconds(5));
    }

    /** E il bean esiste davvero, altrimenti la fabbrica sopra e' una funzione che nessuno chiama. */
    @Test
    @DisplayName("il customizer installa proprio quella fabbrica sul builder di Boot")
    void theCustomizerInstallsIt() {
        var builder = org.springframework.web.client.RestClient.builder();
        new AiConfig().aiHttpTimeouts().customize(builder);
        // RestClient.Builder non espone la fabbrica; il build() con una fabbrica JDK valida non
        // lancia, e il campo si legge per riflessione sul builder di default di Spring.
        Object installed = ReflectionTestUtils.getField(builder, "requestFactory");
        assertThat(installed).isInstanceOf(JdkClientHttpRequestFactory.class);
    }
}
