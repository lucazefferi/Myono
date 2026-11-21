package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.sun.net.httpserver.HttpServer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * La verifica di Cloudflare (21/11, Turnstile) contro un Cloudflare finto: passa solo con {@code "success": true}, un
 * Cloudflare che non risponde non lascia passare niente, e spenta lascia passare tutto come prima.
 */
class TurnstileTest {

    /** Cosa risponde il Cloudflare finto alla chiamata numero n (da 1): lo stato e il corpo, o -1 per non rispondere. */
    private record Answer(int status, String body) {
    }

    private HttpServer cloudflare;
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();
    private IntFunction<Answer> answers = n -> new Answer(200, "{\"success\":true}");
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();
    private final Logger log = (Logger) LoggerFactory.getLogger(Turnstile.class);

    @BeforeEach
    void start() throws IOException {
        cloudflare = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        cloudflare.createContext("/siteverify", exchange -> {
            asked.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Answer answer = answers.apply(calls.incrementAndGet());
            if (answer.status() < 0) {
                try {
                    Thread.sleep(1_500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(Math.max(answer.status(), 200), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        cloudflare.start();
        lines.start();
        log.addAppender(lines);
    }

    @AfterEach
    void stop() {
        cloudflare.stop(0);
        log.detachAppender(lines);
    }

    private Turnstile on() {
        return Turnstiles.at("http://127.0.0.1:" + cloudflare.getAddress().getPort() + "/siteverify",
                Duration.ofMillis(500));
    }

    @Test
    @DisplayName("un gettone che Cloudflare dice buono passa, e Cloudflare riceve il segreto, il gettone e l'indirizzo")
    void aGoodTokenPasses() {
        assertThat(on().check("gettone-buono", "198.51.100.7")).isEqualTo(Turnstile.Result.PASSED);

        assertThat(asked).singleElement().satisfies(body -> assertThat(body)
                .contains("secret=segreto-di-prova").contains("response=gettone-buono")
                .contains("remoteip=198.51.100.7").contains("idempotency_key="));
    }

    @Test
    @DisplayName("un gettone che Cloudflare rifiuta non passa, e non si richiede")
    void aBadTokenIsRefused() {
        answers = n -> new Answer(200, "{\"success\":false,\"error-codes\":[\"invalid-input-response\"]}");

        assertThat(on().check("gettone-falso", "198.51.100.7")).isEqualTo(Turnstile.Result.REFUSED);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("senza gettone, o con uno lunghissimo, si rifiuta senza chiedere a Cloudflare")
    void noTokenNoCall() {
        Turnstile turnstile = on();

        assertThat(turnstile.check(null, "198.51.100.7")).isEqualTo(Turnstile.Result.REFUSED);
        assertThat(turnstile.check(" ", "198.51.100.7")).isEqualTo(Turnstile.Result.REFUSED);
        assertThat(turnstile.check("x".repeat(2049), "198.51.100.7")).isEqualTo(Turnstile.Result.REFUSED);
        assertThat(calls.get()).isZero();
    }

    @Test
    @DisplayName("Cloudflare che non risponde, o risponde 500, non lascia passare: un altro tentativo con la stessa chiave")
    void noAnswerNeverPasses() {
        answers = n -> new Answer(500, "errore");
        assertThat(on().check("gettone", "198.51.100.7")).isEqualTo(Turnstile.Result.NO_ANSWER);
        assertThat(asked).hasSize(2);
        assertThat(keyOf(asked.get(0))).isEqualTo(keyOf(asked.get(1)));

        asked.clear();
        calls.set(0);
        answers = n -> new Answer(-1, "{\"success\":true}");
        assertThat(on().check("gettone", "198.51.100.7")).as("tre secondi, poi basta").isEqualTo(Turnstile.Result.NO_ANSWER);

        calls.set(0);
        answers = n -> n == 1 ? new Answer(500, "errore") : new Answer(200, "{\"success\":true}");
        assertThat(on().check("gettone", "198.51.100.7")).as("il secondo tentativo risponde").isEqualTo(Turnstile.Result.PASSED);

        assertThat(lines.list).as("mai il segreto nel registro").noneMatch(line -> line.getFormattedMessage().contains("segreto"));
    }

    @Test
    @DisplayName("i rifiuti si scrivono una volta al minuto con il motivo, e un segreto sbagliato è un errore che si legge")
    void theRefusalsAreTold() {
        answers = n -> new Answer(200, "{\"success\":false,\"error-codes\":[\"invalid-input-response\"]}");
        Turnstile turnstile = on();
        for (int i = 0; i < 5; i++) {
            turnstile.check("gettone-falso", "198.51.100.7");
        }
        turnstile.check(null, "198.51.100.7");
        assertThat(lines.list).as("una riga sola nel minuto").filteredOn(line -> line.getFormattedMessage().contains("refused"))
                .singleElement().satisfies(line -> assertThat(line.getFormattedMessage()).contains("invalid-input-response"));

        answers = n -> new Answer(200, "{\"success\":false,\"error-codes\":[\"invalid-input-secret\"]}");
        turnstile.check("gettone", "198.51.100.7");
        assertThat(lines.list).anySatisfy(line -> {
            assertThat(line.getLevel()).isEqualTo(ch.qos.logback.classic.Level.ERROR);
            assertThat(line.getFormattedMessage()).contains("private key on Railway is wrong");
        });
        assertThat(lines.list).noneMatch(line -> line.getFormattedMessage().contains("segreto-di-prova"));
    }

    @Test
    @DisplayName("una risposta che non è il JSON di Cloudflare non lascia passare")
    void aStrangeAnswerIsRefused() {
        answers = n -> new Answer(200, "{\"success\":\"true\"}");
        assertThat(on().check("gettone", "198.51.100.7")).isEqualTo(Turnstile.Result.REFUSED);

        answers = n -> new Answer(200, "<html>non è JSON</html>");
        assertThat(on().check("gettone", "198.51.100.7")).isEqualTo(Turnstile.Result.NO_ANSWER);
    }

    @Test
    @DisplayName("spenta senza tutte e due le chiavi: niente widget e tutto passa, come prima")
    void offWithoutBothKeys() {
        String url = "http://127.0.0.1:" + cloudflare.getAddress().getPort() + "/siteverify";
        for (Turnstile off : List.of(Turnstiles.off(), new Turnstile("chiave", "", url), new Turnstile("", "segreto", url))) {
            assertThat(off.enabled()).isFalse();
            assertThat(off.siteKey()).isEmpty();
            assertThat(off.check(null, "198.51.100.7")).isEqualTo(Turnstile.Result.PASSED);
        }
        assertThat(calls.get()).isZero();
        assertThat(on().siteKey()).isEqualTo("chiave-pubblica-di-prova");
    }

    private static String keyOf(String body) {
        return body.replaceAll(".*idempotency_key=([^&]+).*", "$1");
    }
}
