package app.myono.service.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * L'invio ad Apple (27/11): il gettone JWT firmato ES256 che Apple sa leggere, tenuto cinquanta minuti, e le risposte di
 * Apple lette per quello che dicono. Senza rete: il client HTTP è finto.
 */
class ApnsSenderTest {

    private static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    private static KeyPair keys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> answer(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    @Test
    @DisplayName("il gettone è un JWT ES256 con il Key ID e il Team ID, che la chiave pubblica verifica")
    void theTokenIsSignedAsAppleWants() throws Exception {
        KeyPair pair = keys();
        ApnsSender sender = new ApnsSender(pair.getPrivate(), "KEY1234567", "TEAM123456", "app.myono.mobile",
                "api.push.apple.com", mock(HttpClient.class), Clock.fixed(NOW, ZoneOffset.UTC));

        String[] parts = sender.token().split("\\.");
        assertThat(new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8))
                .contains("\"alg\":\"ES256\"").contains("\"kid\":\"KEY1234567\"");
        assertThat(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
                .contains("\"iss\":\"TEAM123456\"").contains("\"iat\":" + NOW.getEpochSecond());
        Signature verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
        verifier.initVerify(pair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verifier.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
    }

    @Test
    @DisplayName("il gettone si tiene cinquanta minuti, poi si rifirma")
    void theTokenIsKeptFiftyMinutes() throws Exception {
        KeyPair pair = keys();
        Clock[] clock = {Clock.fixed(NOW, ZoneOffset.UTC)};
        Clock moving = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return clock[0].instant(); }
        };
        ApnsSender sender = new ApnsSender(pair.getPrivate(), "KEY1234567", "TEAM123456", "app.myono.mobile",
                "api.push.apple.com", mock(HttpClient.class), moving);
        String first = sender.token();
        clock[0] = Clock.fixed(NOW.plusSeconds(49 * 60), ZoneOffset.UTC);
        assertThat(sender.token()).isEqualTo(first);
        clock[0] = Clock.fixed(NOW.plusSeconds(50 * 60), ZoneOffset.UTC);
        assertThat(sender.token()).isNotEqualTo(first);
    }

    @Test
    @DisplayName("consegnata, codice non più valido (410), gettone scaduto rinnovato una volta")
    @SuppressWarnings("unchecked")
    void appleAnswersAreRead() throws Exception {
        HttpClient http = mock(HttpClient.class);
        ApnsSender sender = new ApnsSender(keys().getPrivate(), "KEY1234567", "TEAM123456", "app.myono.mobile",
                "api.push.apple.com", http, Clock.fixed(NOW, ZoneOffset.UTC));
        HttpResponse<String> ok = answer(200, "");
        HttpResponse<String> gone = answer(410, "{\"reason\":\"Unregistered\"}");
        HttpResponse<String> expired = answer(403, "{\"reason\":\"ExpiredProviderToken\"}");

        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(ok);
        assertThat(sender.send("ab".repeat(32), "Myono", "Ciao", "id-1")).isEqualTo(PushOutcome.SENT);

        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(gone);
        assertThat(sender.send("ab".repeat(32), "Myono", "Ciao", "id-1")).isEqualTo(PushOutcome.GONE);

        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(expired, ok);
        assertThat(sender.send("ab".repeat(32), "Myono", "Ciao", "id-1")).isEqualTo(PushOutcome.SENT);
    }

    @Test
    @DisplayName("BadDeviceToken e DeviceTokenNotForTopic, che Apple dà anche a un server configurato male, non cancellano il telefono")
    @SuppressWarnings("unchecked")
    void aWrongSetUpDoesNotForgetThePhones() throws Exception {
        HttpClient http = mock(HttpClient.class);
        ApnsSender sender = new ApnsSender(keys().getPrivate(), "KEY1234567", "TEAM123456", "app.myono.mobile",
                "api.sandbox.push.apple.com", http, Clock.fixed(NOW, ZoneOffset.UTC));
        for (String reason : new String[] {"BadDeviceToken", "DeviceTokenNotForTopic"}) {
            HttpResponse<String> refused = answer(400, "{\"reason\":\"" + reason + "\"}");
            when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(refused);
            assertThat(sender.send("ab".repeat(32), "Myono", "Ciao", "id-1")).as(reason).isEqualTo(PushOutcome.FAILED);
        }
    }

    @Test
    @DisplayName("la richiesta: l'indirizzo del telefono, il topic, alert, priorità 10, e il messaggio come collapse id")
    @SuppressWarnings("unchecked")
    void theRequestIsWhatAppleAsks() throws Exception {
        HttpClient http = mock(HttpClient.class);
        HttpResponse<String> ok = answer(200, "");
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(ok);
        ApnsSender sender = new ApnsSender(keys().getPrivate(), "KEY1234567", "TEAM123456", "app.myono.mobile",
                "api.push.apple.com", http, Clock.fixed(NOW, ZoneOffset.UTC));

        sender.send("ab".repeat(32), "Myono", "Ciao", "id-1");

        ArgumentCaptor<HttpRequest> sent = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(1)).send(sent.capture(), any(HttpResponse.BodyHandler.class));
        HttpRequest request = sent.getValue();
        assertThat(request.uri().toString()).isEqualTo("https://api.push.apple.com/3/device/" + "ab".repeat(32));
        assertThat(request.headers().firstValue("apns-topic")).contains("app.myono.mobile");
        assertThat(request.headers().firstValue("apns-push-type")).contains("alert");
        assertThat(request.headers().firstValue("apns-priority")).contains("10");
        assertThat(request.headers().firstValue("apns-collapse-id")).contains("id-1");
    }

    @Test
    @DisplayName("un flame porta solo il tipo e l'id dell'allenamento, accanto ad aps; un messaggio del coach dice «chat»")
    @SuppressWarnings("unchecked")
    void theTapTravelsAsAKindAndAnId() throws Exception {
        HttpClient http = mock(HttpClient.class);
        HttpResponse<String> ok = answer(200, "");
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(ok);
        ApnsSender sender = new ApnsSender(keys().getPrivate(), "KEY1234567", "TEAM123456", "app.myono.mobile",
                "api.push.apple.com", http, Clock.fixed(NOW, ZoneOffset.UTC));
        UUID run = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

        sender.send("ab".repeat(32), "Myono", "Anna ha assegnato un flame", "flame-1", PushTap.flame(run));
        sender.send("ab".repeat(32), "Myono", "Ciao", "id-1");

        ArgumentCaptor<HttpRequest> sent = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(2)).send(sent.capture(), any(HttpResponse.BodyHandler.class));
        JsonNode flame = new ObjectMapper()
                .readTree(RequestBodies.of(sent.getAllValues().get(0)));
        assertThat(flame.path("kind").asString("")).isEqualTo("flame");
        assertThat(flame.path("target").asString("")).isEqualTo(run.toString());
        assertThat(flame.path("aps").path("alert").path("body").asString("")).isEqualTo("Anna ha assegnato un flame");
        assertThat(RequestBodies.of(sent.getAllValues().get(0))).doesNotContain("http").doesNotContain("/activities");
        JsonNode chat = new ObjectMapper()
                .readTree(RequestBodies.of(sent.getAllValues().get(1)));
        assertThat(chat.path("kind").asString("")).isEqualTo("chat");
    }

    @Test
    @DisplayName("senza chiave, o senza Key ID o Team ID, è spento e non chiama Apple")
    void withoutKeysItIsOff() throws Exception {
        HttpClient http = mock(HttpClient.class);
        assertThat(new ApnsSender(null, "K", "T", "app.myono.mobile", "h", http, Clock.systemUTC()).enabled()).isFalse();
        ApnsSender noTeam = new ApnsSender(keys().getPrivate(), "K", "", "app.myono.mobile", "h", http, Clock.systemUTC());
        assertThat(noTeam.enabled()).isFalse();
        assertThat(noTeam.send("t", "Myono", "b", "i")).isEqualTo(PushOutcome.FAILED);
        org.mockito.Mockito.verifyNoInteractions(http);
    }
}
