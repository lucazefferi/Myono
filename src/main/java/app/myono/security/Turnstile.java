package app.myono.security;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Cloudflare Turnstile, la verifica contro i programmi automatici (21/11, DA-FARE §95, come in Fedelix): la pagina mostra il
 * widget, il browser manda il suo gettone con il modulo, e qui il server chiede a Cloudflare ({@code siteverify}) se il gettone
 * è buono. Tre secondi, un altro tentativo, e mai «passa lo stesso»: se Cloudflare non risponde, il modulo non passa.
 *
 * <p>Perché serve: la registrazione ha un tetto della piattaforma (50 all'ora) che si riempie da fuori, da diciassette reti
 * (scan giro 4), e allora ogni iscrizione vera legge «riprova fra un'ora». Un programma che non passa la verifica non arriva a
 * quel conto.
 *
 * <p><b>Spenta finché non ci sono le due chiavi</b>, come la porta di Cloudflare ({@code OriginGate}): la pubblica
 * ({@code app.turnstile.site-key}, nel repository) e la segreta ({@code APP_TURNSTILE_SECRET}, solo su Railway). Spenta, la
 * pagina non mostra il widget e {@link #check} lascia passare, cioè tutto come prima. Diverso da Fedelix, che senza la segreta
 * rifiuta tutto: lì il widget è nato con il servizio, qui il servizio c'è già, e la chiave arriva dopo il codice.
 */
@Component
public class Turnstile {

    /** Cosa ha detto Cloudflare di un gettone. */
    public enum Result { PASSED, REFUSED, NO_ANSWER }

    /** Il nome del campo che il widget aggiunge al modulo. */
    public static final String FIELD = "cf-turnstile-response";

    private static final Logger log = LoggerFactory.getLogger(Turnstile.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(3);
    private static final int TRIES = 2;
    /** Un gettone vero è lungo qualche centinaio di caratteri; uno più lungo non va mandato a Cloudflare. */
    private static final int MAX_TOKEN_LENGTH = 2048;

    private final String siteKey;
    private final String secret;
    private final URI verifyUrl;
    private final HttpClient http;
    private final Duration timeout;
    private final ObjectMapper json = new ObjectMapper();

    public Turnstile(@Value("${app.turnstile.site-key:}") String siteKey,
            @Value("${app.turnstile.secret:}") String secret,
            @Value("${app.turnstile.verify-url:https://challenges.cloudflare.com/turnstile/v0/siteverify}") String verifyUrl) {
        this(siteKey, secret, verifyUrl, TIMEOUT);
    }

    /** Per le prove: {@code timeout} è il tetto di una chiamata a Cloudflare. */
    Turnstile(String siteKey, String secret, String verifyUrl, Duration timeout) {
        this.siteKey = siteKey == null ? "" : siteKey.strip();
        this.secret = secret == null ? "" : secret.strip();
        this.verifyUrl = URI.create(verifyUrl.strip());
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
        if (this.siteKey.isEmpty() != this.secret.isEmpty()) {
            log.warn("Turnstile is off: it needs both keys, the public one and the private one from the environment");
        }
    }

    /** Accesa: ci sono tutte e due le chiavi. */
    public boolean enabled() {
        return !siteKey.isEmpty() && !secret.isEmpty();
    }

    /** La chiave pubblica per la pagina; vuota quando la verifica è spenta, e allora la pagina non mostra il widget. */
    public String siteKey() {
        return enabled() ? siteKey : "";
    }

    /**
     * Chiede a Cloudflare del gettone di un modulo. Spenta, lascia passare. {@code clientIp} è l'indirizzo del browser che
     * l'ha mandato, quello di {@code ClientIpResolver}.
     */
    public Result check(String token, String clientIp) {
        if (!enabled()) {
            return Result.PASSED;
        }
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
            return Result.REFUSED;
        }
        // La stessa chiave ai due tentativi: se la prima risposta si è persa, Cloudflare la ripete invece di dire che il
        // gettone è già stato usato.
        String idempotencyKey = UUID.randomUUID().toString();
        for (int attempt = 1; attempt <= TRIES; attempt++) {
            Result result = ask(token, clientIp, idempotencyKey);
            if (result != Result.NO_ANSWER) {
                return result;
            }
        }
        log.warn("Turnstile siteverify did not answer after {} tries: the form is refused", TRIES);
        return Result.NO_ANSWER;
    }

    private Result ask(String token, String clientIp, String idempotencyKey) {
        String body = "secret=" + encode(secret) + "&response=" + encode(token) + "&idempotency_key="
                + encode(idempotencyKey) + (clientIp == null ? "" : "&remoteip=" + encode(clientIp));
        HttpRequest request = HttpRequest.newBuilder(verifyUrl).timeout(timeout)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            HttpResponse<String> answer = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() != 200) {
                log.warn("Turnstile siteverify answered {}", answer.statusCode());
                return Result.NO_ANSWER;
            }
            JsonNode success = json.readTree(answer.body()).path("success");
            return success.isBoolean() && success.booleanValue() ? Result.PASSED : Result.REFUSED;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.NO_ANSWER;
        } catch (IOException | RuntimeException e) {
            // Solo il nome della classe: il messaggio potrebbe contenere la richiesta, e con lei il segreto.
            log.warn("Turnstile siteverify did not answer: {}", e.getClass().getSimpleName());
            return Result.NO_ANSWER;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
