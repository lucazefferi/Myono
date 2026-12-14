package app.myono.service.push;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Le notifiche verso i telefoni Android, con Firebase Cloud Messaging, l'API v1 (27/11). Senza l'SDK di Firebase nel
 * server, che porterebbe con sé grpc e guava: una chiamata HTTP, con un gettone OAuth2 ottenuto firmando (RS256) con la
 * chiave del service account e tenuto fino a cinque minuti prima che scada.
 *
 * <p>Il messaggio è di soli dati: la notifica la costruisce l'app (titolo, tre righe, il tocco che apre la chat), e la
 * tace se la chat è già sullo schermo. Spento senza il JSON del service account ({@code MYONO_FCM_SERVICE_ACCOUNT}).
 * Il codice del telefono e la chiave non vanno mai nel registro.
 */
@Component
public final class FcmSender {

    private static final Logger log = LoggerFactory.getLogger(FcmSender.class);

    static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final PrivateKey key;
    private final String clientEmail;
    private final String projectId;
    private final String tokenUri;
    private final HttpClient http;
    private final Clock clock;

    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();
    private String accessToken;
    private Instant accessUntil = Instant.EPOCH;

    @Autowired
    public FcmSender(@Value("${app.push.enabled:true}") boolean enabled,
            @Value("${app.push.fcm.service-account:}") String serviceAccount) {
        this(enabled ? serviceAccount : "", HttpClient.newBuilder().version(HttpClient.Version.HTTP_2)
                .connectTimeout(Duration.ofSeconds(5)).build(), Clock.systemUTC());
        log.info("Push Android: {}", enabled() ? "on" : "off");
    }

    FcmSender(String serviceAccount, HttpClient http, Clock clock) {
        String json = PushKeys.plain(serviceAccount);
        PrivateKey readKey = null;
        String email = "";
        String project = "";
        String uri = "https://oauth2.googleapis.com/token";
        if (!json.isEmpty()) {
            try {
                JsonNode account = JSON.readTree(json);
                readKey = PushKeys.privateKey(account.path("private_key").asString(""), "RSA");
                email = account.path("client_email").asString("");
                project = account.path("project_id").asString("");
                String given = account.path("token_uri").asString("");
                // Solo l'indirizzo di Google: un JSON con un altro token_uri non manda la chiave firmata altrove.
                if (given.equals(uri)) {
                    uri = given;
                }
            } catch (tools.jackson.core.JacksonException | java.security.GeneralSecurityException
                    | IllegalArgumentException unreadable) {
                log.warn("Push Android: the Firebase service account cannot be read, notifications to Android are off");
                readKey = null;
            }
        }
        this.key = readKey;
        this.clientEmail = email;
        this.projectId = project;
        this.tokenUri = uri;
        this.http = http;
        this.clock = clock;
    }

    /** Se c'è tutto per mandare: la chiave, l'email del service account e il progetto. */
    public boolean enabled() {
        return key != null && !clientEmail.isEmpty() && projectId.matches("[a-z0-9-]{4,40}");
    }

    /**
     * Manda una notifica a un telefono Android. Un gettone rifiutato si rinnova una volta; un 429 o un errore di Google si
     * riprovano al più due volte, dopo un secondo e dopo quattro.
     *
     * @param id l'id del messaggio: l'app lo usa come etichetta, e lo stesso messaggio non compare due volte
     */
    public PushOutcome send(String deviceToken, String title, String body, String id) {
        return send(deviceToken, title, body, id, PushTap.CHAT);
    }

    /** The same, with what a tap opens: the kind and the workout's id travel in the data, never an address. */
    public PushOutcome send(String deviceToken, String title, String body, String id, PushTap tap) {
        if (!enabled()) {
            return PushOutcome.FAILED;
        }
        boolean renewed = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpResponse<String> response;
            try {
                response = http.send(request(deviceToken, title, body, id, tap), HttpResponse.BodyHandlers.ofString());
            } catch (IOException failed) {
                if (!ApnsSender.pause(attempt)) {
                    return PushOutcome.FAILED;
                }
                continue;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return PushOutcome.FAILED;
            } catch (IllegalStateException noToken) {
                log.warn("Push Android: no access token from Google");
                return PushOutcome.FAILED;
            }
            int status = response.statusCode();
            String code = errorCodeOf(response.body());
            if (status == 200) {
                return PushOutcome.SENT;
            }
            // Solo UNREGISTERED: un 404 senza codice è anche un project_id sbagliato, e cancellava i telefoni di tutti.
            if ("UNREGISTERED".equals(code)) {
                return PushOutcome.GONE;
            }
            if (status == 401 && !renewed) {
                renewed = true;
                forgetAccess();
                continue;
            }
            if ((status == 429 || status >= 500) && ApnsSender.pause(attempt)) {
                continue;
            }
            log.warn("Push Android refused: status={} code={}", status, code);
            return PushOutcome.FAILED;
        }
        return PushOutcome.FAILED;
    }

    private HttpRequest request(String deviceToken, String title, String body, String id, PushTap tap)
            throws IOException, InterruptedException {
        Map<String, Object> message = Map.of("message", Map.of(
                "token", deviceToken,
                "data", Map.of("title", title, "body", body, "id", id, "kind", tap.kind(), "target", tap.target()),
                "android", Map.of("priority", "HIGH", "ttl", "86400s")));
        return HttpRequest.newBuilder(URI.create("https://fcm.googleapis.com/v1/projects/" + projectId + "/messages:send"))
                .timeout(Duration.ofSeconds(10))
                .header("authorization", "Bearer " + access())
                .header("content-type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(message), StandardCharsets.UTF_8))
                .build();
    }

    /** Il gettone OAuth2: chiesto a Google con un JWT firmato, e tenuto fino a cinque minuti prima che scada. */
    String access() throws IOException, InterruptedException {
        lock.lock();
        try {
            return accessLocked();
        } finally {
            lock.unlock();
        }
    }

    private String accessLocked() throws IOException, InterruptedException {
        Instant now = clock.instant();
        if (accessToken != null && now.isBefore(accessUntil)) {
            return accessToken;
        }
        String form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8)
                + "&assertion=" + URLEncoder.encode(assertion(now), StandardCharsets.UTF_8);
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(tokenUri))
                .timeout(Duration.ofSeconds(10))
                .header("content-type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Google token " + response.statusCode());
        }
        JsonNode answer;
        try {
            answer = JSON.readTree(response.body());
        } catch (tools.jackson.core.JacksonException unreadable) {
            // Un 200 con un corpo che non è JSON (un proxy, una pagina): un rifiuto di questo telefono, non un errore che
            // ferma il giro degli altri telefoni dell'atleta.
            throw new IllegalStateException("Google token unreadable", unreadable);
        }
        String token = answer.path("access_token").asString("");
        long seconds = answer.path("expires_in").asLong(0);
        if (token.isEmpty() || seconds <= 0) {
            throw new IllegalStateException("Google token unreadable");
        }
        accessToken = token;
        accessUntil = now.plusSeconds(Math.max(60, seconds - 300));
        return accessToken;
    }

    private void forgetAccess() {
        lock.lock();
        try {
            accessToken = null;
        } finally {
            lock.unlock();
        }
    }

    /** Il JWT che chiede il gettone: l'email del service account, lo scopo di FCM, un'ora. */
    String assertion(Instant now) {
        String header = PushKeys.url("{\"alg\":\"RS256\",\"typ\":\"JWT\"}");
        String claims = PushKeys.url(JSON.writeValueAsString(Map.of(
                "iss", clientEmail, "scope", SCOPE, "aud", tokenUri,
                "iat", now.getEpochSecond(), "exp", now.getEpochSecond() + 3600)));
        try {
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(key);
            signer.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
            return header + "." + claims + "." + PushKeys.url(signer.sign());
        } catch (java.security.GeneralSecurityException failed) {
            throw new IllegalStateException("Firebase assertion cannot be signed", failed);
        }
    }

    private static String errorCodeOf(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            for (JsonNode detail : JSON.readTree(body).path("error").path("details")) {
                String code = detail.path("errorCode").asString("");
                if (!code.isEmpty()) {
                    return code;
                }
            }
            return null;
        } catch (tools.jackson.core.JacksonException unreadable) {
            return null;
        }
    }
}
