package app.myono.service.push;

import java.io.IOException;
import java.net.URI;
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
 * Le notifiche verso gli iPhone, con Apple Push Notification service (27/11). Direttamente, senza librerie: una
 * connessione HTTP/2 sola, riusata da tutti gli invii, e un gettone JWT firmato ES256 con la chiave .p8 di Apple, tenuto
 * cinquanta minuti (Apple rifiuta un gettone più vecchio di un'ora, e uno rinnovato più spesso di venti minuti).
 *
 * <p>Spento senza la chiave, il suo id e l'id del team ({@code MYONO_APNS_*}): le configura Luca, e fino ad allora
 * non parte niente. Il codice del telefono e la chiave non vanno mai nel registro.
 */
@Component
public final class ApnsSender {

    private static final Logger log = LoggerFactory.getLogger(ApnsSender.class);

    /** Quanto si tiene un gettone: Apple lo vuole fra i venti minuti e l'ora. */
    static final Duration TOKEN_LIFE = Duration.ofMinutes(50);

    /** Una notifica non consegnata entro un giorno non serve più. */
    static final Duration EXPIRES_AFTER = Duration.ofDays(1);

    private static final ObjectMapper JSON = new ObjectMapper();

    private final PrivateKey key;
    private final String keyId;
    private final String teamId;
    private final String topic;
    private final String host;
    private final HttpClient http;
    private final Clock clock;

    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();
    private String jwt;
    private Instant jwtAt = Instant.EPOCH;

    @Autowired
    public ApnsSender(@Value("${app.push.enabled:true}") boolean enabled,
            @Value("${app.push.apns.key:}") String key,
            @Value("${app.push.apns.key-id:}") String keyId,
            @Value("${app.push.apns.team-id:}") String teamId,
            @Value("${app.push.apns.topic:app.myono.mobile}") String topic,
            @Value("${app.push.apns.host:api.push.apple.com}") String host) {
        this(enabled ? parse(key) : null, keyId, teamId, topic, host,
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_2).connectTimeout(Duration.ofSeconds(5)).build(),
                Clock.systemUTC());
        log.info("Push iOS: {}", enabled() ? "on" : "off");
    }

    ApnsSender(PrivateKey key, String keyId, String teamId, String topic, String host, HttpClient http, Clock clock) {
        this.key = key;
        this.keyId = keyId == null ? "" : keyId.strip();
        this.teamId = teamId == null ? "" : teamId.strip();
        this.topic = topic;
        this.host = host;
        this.http = http;
        this.clock = clock;
    }

    private static PrivateKey parse(String key) {
        String pem = PushKeys.plain(key);
        if (pem.isEmpty()) {
            return null;
        }
        try {
            return PushKeys.privateKey(pem, "EC");
        } catch (java.security.GeneralSecurityException | IllegalArgumentException unreadable) {
            log.warn("Push iOS: the APNs key cannot be read, notifications to iPhones are off");
            return null;
        }
    }

    /** Se c'è tutto per mandare: la chiave letta, il suo id e l'id del team. */
    public boolean enabled() {
        return key != null && !keyId.isEmpty() && !teamId.isEmpty();
    }

    /**
     * Manda una notifica a un iPhone. Un gettone scaduto si rinnova una volta; un 429 o un errore di Apple si riprovano al
     * più due volte, dopo un secondo e dopo quattro.
     *
     * @param collapse l'id del messaggio: Apple non mostra due volte la stessa notifica rimandata
     */
    public PushOutcome send(String deviceToken, String title, String body, String collapse) {
        return send(deviceToken, title, body, collapse, PushTap.CHAT);
    }

    /** The same, with what a tap opens: the kind and the workout's id travel beside {@code aps}, never an address. */
    public PushOutcome send(String deviceToken, String title, String body, String collapse, PushTap tap) {
        if (!enabled()) {
            return PushOutcome.FAILED;
        }
        boolean renewed = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpResponse<String> response;
            String signed = token();
            try {
                response = http.send(request(deviceToken, title, body, collapse, tap, signed),
                        HttpResponse.BodyHandlers.ofString());
            } catch (IOException failed) {
                if (!pause(attempt)) {
                    return PushOutcome.FAILED;
                }
                continue;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return PushOutcome.FAILED;
            }
            int status = response.statusCode();
            String reason = reasonOf(response.body());
            if (status == 200) {
                return PushOutcome.SENT;
            }
            // Solo il codice che Apple dice morto se ne va. BadDeviceToken e DeviceTokenNotForTopic Apple li dà anche a un server
            // configurato male (l'host sandbox con un'app di TestFlight, un topic sbagliato): presi per «via», al primo messaggio
            // si cancellavano i telefoni di tutti (revisione del 28/11). Restano un rifiuto, con la riga nel registro.
            if (status == 410 || "Unregistered".equals(reason)) {
                return PushOutcome.GONE;
            }
            if (status == 403 && "ExpiredProviderToken".equals(reason) && !renewed) {
                renewed = true;
                forgetToken(signed);
                continue;
            }
            if ((status == 429 || status >= 500) && pause(attempt)) {
                continue;
            }
            log.warn("Push iOS refused: status={} reason={}", status, reason);
            return PushOutcome.FAILED;
        }
        return PushOutcome.FAILED;
    }

    private HttpRequest request(String deviceToken, String title, String body, String collapse, PushTap tap,
            String signed) {
        Map<String, Object> payload = Map.of("aps", Map.of(
                "alert", Map.of("title", title, "body", body),
                "sound", "default",
                "thread-id", "Myono"),
                "kind", tap.kind(), "target", tap.target());
        return HttpRequest.newBuilder(URI.create("https://" + host + "/3/device/" + deviceToken))
                .timeout(Duration.ofSeconds(10))
                .header("authorization", "bearer " + signed)
                .header("apns-topic", topic)
                .header("apns-push-type", "alert")
                .header("apns-priority", "10")
                .header("apns-expiration", String.valueOf(clock.instant().plus(EXPIRES_AFTER).getEpochSecond()))
                .header("apns-collapse-id", collapse)
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload), StandardCharsets.UTF_8))
                .build();
    }

    /** Il gettone JWT: rifirmato solo quando è più vecchio di {@link #TOKEN_LIFE}. */
    String token() {
        lock.lock();
        try {
            Instant now = clock.instant();
            if (jwt == null || !now.isBefore(jwtAt.plus(TOKEN_LIFE))) {
                jwt = sign(now);
                jwtAt = now;
            }
            return jwt;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Dimentica il gettone che Apple ha detto scaduto, e solo quello: con quattro invii insieme, ognuno che lo annullasse
     * annullerebbe anche quello appena rifirmato da un altro, e Apple risponde TooManyProviderTokenUpdates.
     */
    private void forgetToken(String used) {
        lock.lock();
        try {
            if (used.equals(jwt)) {
                jwt = null;
            }
        } finally {
            lock.unlock();
        }
    }

    private String sign(Instant now) {
        String header = PushKeys.url("{\"alg\":\"ES256\",\"kid\":\"" + keyId + "\"}");
        String claims = PushKeys.url("{\"iss\":\"" + teamId + "\",\"iat\":" + now.getEpochSecond() + "}");
        try {
            Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
            signer.initSign(key);
            signer.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
            return header + "." + claims + "." + PushKeys.url(signer.sign());
        } catch (java.security.GeneralSecurityException failed) {
            throw new IllegalStateException("APNs token cannot be signed", failed);
        }
    }

    private static String reasonOf(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            JsonNode reason = JSON.readTree(body).get("reason");
            return reason == null ? null : reason.asString("");
        } catch (tools.jackson.core.JacksonException unreadable) {
            return null;
        }
    }

    /** L'attesa prima del nuovo tentativo: un secondo, poi quattro; falso quando i tentativi sono finiti. */
    static boolean pause(int attempt) {
        if (attempt >= 2) {
            return false;
        }
        try {
            Thread.sleep(attempt == 0 ? 1_000 : 4_000);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
