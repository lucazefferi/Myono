package app.myono.service.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * L'invio a Google, Firebase Cloud Messaging v1 (27/11): il JWT RS256 del service account, il gettone OAuth2 chiesto una
 * volta e tenuto, e le risposte di Google lette per quello che dicono. Senza rete: il client HTTP è finto.
 */
class FcmSenderTest {

    private static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");
    private static final String FCM_TOKEN = "f".repeat(150);

    private static KeyPair keys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static String account(KeyPair pair) {
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(pair.getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n";
        return new ObjectMapper().writeValueAsString(Map.of(
                "type", "service_account", "project_id", "myono-test", "private_key", pem,
                "client_email", "push@myono-test.iam.gserviceaccount.com",
                "token_uri", "https://oauth2.googleapis.com/token"));
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> answer(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    @Test
    @DisplayName("il JWT del service account: RS256, l'email, lo scopo di FCM, l'indirizzo dei gettoni; la chiave pubblica lo verifica")
    void theAssertionIsWhatGoogleAsks() throws Exception {
        KeyPair pair = keys();
        FcmSender sender = new FcmSender(account(pair), mock(HttpClient.class), Clock.fixed(NOW, ZoneOffset.UTC));
        assertThat(sender.enabled()).isTrue();

        String[] parts = sender.assertion(NOW).split("\\.");
        String claims = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        assertThat(claims).contains("push@myono-test.iam.gserviceaccount.com").contains(FcmSender.SCOPE)
                .contains("https://oauth2.googleapis.com/token");
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(pair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verifier.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
    }

    @Test
    @DisplayName("il gettone si chiede una volta; consegnata, e un codice non più registrato (404) si dice")
    @SuppressWarnings("unchecked")
    void googleAnswersAreRead() throws Exception {
        HttpClient http = mock(HttpClient.class);
        AtomicInteger tokens = new AtomicInteger();
        int[] sendStatus = {200};
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenAnswer(call -> {
            HttpRequest request = call.getArgument(0);
            if (request.uri().getHost().equals("oauth2.googleapis.com")) {
                tokens.incrementAndGet();
                return answer(200, "{\"access_token\":\"ya29.test\",\"expires_in\":3600}");
            }
            assertThat(request.uri().toString())
                    .isEqualTo("https://fcm.googleapis.com/v1/projects/myono-test/messages:send");
            assertThat(request.headers().firstValue("authorization")).contains("Bearer ya29.test");
            return sendStatus[0] == 200 ? answer(200, "{}")
                    : answer(404, "{\"error\":{\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}");
        });
        FcmSender sender = new FcmSender(account(keys()), http, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(sender.send(FCM_TOKEN, "Myono", "Ciao", "id-1")).isEqualTo(PushOutcome.SENT);
        sendStatus[0] = 404;
        assertThat(sender.send(FCM_TOKEN, "Myono", "Ciao", "id-2")).isEqualTo(PushOutcome.GONE);
        assertThat(tokens.get()).as("un gettone per un'ora, non uno per invio").isEqualTo(1);
    }

    @Test
    @DisplayName("un flame porta solo il tipo e l'id dell'allenamento nei dati, mai un indirizzo")
    @SuppressWarnings("unchecked")
    void theTapTravelsAsAKindAndAnId() throws Exception {
        HttpClient http = mock(HttpClient.class);
        List<HttpRequest> sent = new ArrayList<>();
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenAnswer(call -> {
            HttpRequest request = call.getArgument(0);
            if (request.uri().getHost().equals("oauth2.googleapis.com")) {
                return answer(200, "{\"access_token\":\"ya29.test\",\"expires_in\":3600}");
            }
            sent.add(request);
            return answer(200, "{}");
        });
        FcmSender sender = new FcmSender(account(keys()), http, Clock.fixed(NOW, ZoneOffset.UTC));
        UUID run = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

        sender.send(FCM_TOKEN, "Myono", "Anna ha assegnato un flame", "flame-1", PushTap.flame(run));

        String body = RequestBodies.of(sent.get(0));
        JsonNode data = new ObjectMapper().readTree(body).path("message").path("data");
        assertThat(data.path("kind").asString("")).isEqualTo("flame");
        assertThat(data.path("target").asString("")).isEqualTo(run.toString());
        assertThat(body).doesNotContain("/activities");
    }

    @Test
    @DisplayName("un 404 senza UNREGISTERED (un progetto sbagliato) non cancella; un gettone illeggibile è un rifiuto, non un errore")
    @SuppressWarnings("unchecked")
    void aWrongSetUpDoesNotForgetThePhones() throws Exception {
        HttpClient http = mock(HttpClient.class);
        boolean[] brokenToken = {false};
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenAnswer(call -> {
            HttpRequest request = call.getArgument(0);
            if (request.uri().getHost().equals("oauth2.googleapis.com")) {
                return brokenToken[0] ? answer(200, "<html>proxy</html>")
                        : answer(200, "{\"access_token\":\"ya29.test\",\"expires_in\":3600}");
            }
            return answer(404, "{\"error\":{\"code\":404,\"status\":\"NOT_FOUND\"}}");
        });
        assertThat(new FcmSender(account(keys()), http, Clock.fixed(NOW, ZoneOffset.UTC))
                .send(FCM_TOKEN, "Myono", "Ciao", "id-1")).isEqualTo(PushOutcome.FAILED);

        brokenToken[0] = true;
        assertThat(new FcmSender(account(keys()), http, Clock.fixed(NOW, ZoneOffset.UTC))
                .send(FCM_TOKEN, "Myono", "Ciao", "id-1")).isEqualTo(PushOutcome.FAILED);
    }

    @Test
    @DisplayName("senza il service account, o con un JSON illeggibile, è spento")
    void withoutTheAccountItIsOff() {
        assertThat(new FcmSender("", mock(HttpClient.class), Clock.systemUTC()).enabled()).isFalse();
        assertThat(new FcmSender("{\"private_key\":\"no\"}", mock(HttpClient.class), Clock.systemUTC()).enabled()).isFalse();
    }
}
