package app.hybrx.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il secchio di un atleta non si svuota perché degli sconosciuti hanno riempito la cache.
 *
 * <p>Giro 3 dello scan (GDPR-2, e S-055 riaperta per un'altra strada). I limiti orari e giornalieri
 * degli atleti - la chat, le foto, i file - stavano nella stessa cache delle chiavi dei visitatori
 * anonimi, e la registrazione ne creava una per ogni indirizzo, anche con il modulo vuoto: da un
 * IPv6 ogni richiesta è un indirizzo nuovo. Abbastanza chiavi nuove cacciavano i secchi già spesi,
 * e chi aveva un account si ridava la chat da trecento. Gli atleti sono tanti quanti gli account; gli
 * sconosciuti no, e stanno su un ripiano loro. Qui la cache è piccola apposta.
 */
class AnAthletesLimitIsNotWashedOutByStrangersTest {

    @Test
    @DisplayName("mille registrazioni da indirizzi nuovi non ridanno la chat a chi l'ha finita")
    void strangersDoNotRefillAnAthlete() {
        RateLimiter limiter = new RateLimiter(100);
        UUID athlete = UUID.randomUUID();
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryConsumeFor(athlete, "chat", 3, Duration.ofDays(1))).isTrue();
        }
        assertThat(limiter.tryConsumeFor(athlete, "chat", 3, Duration.ofDays(1))).isFalse();

        for (int i = 0; i < 1_000; i++) {
            limiter.tryConsume("register:net:2001:db8:" + i + "::/64", 3, Duration.ofHours(1));
        }

        assertThat(limiter.tryConsumeFor(athlete, "chat", 3, Duration.ofDays(1)))
                .as("il secchio dell'atleta è ancora vuoto")
                .isFalse();
    }

    /** Un limite di un atleta scritto a mano con {@code ":user:"} starebbe fra gli sconosciuti. */
    private static final Pattern ATHLETE_KEY_BY_HAND =
            Pattern.compile("tryConsume\\(\\s*\"[^\"]*:user:");

    @Test
    @DisplayName("ogni limite di un atleta passa da tryConsumeFor")
    void everyAthletesLimitIsOnTheirShelf() throws IOException {
        List<String> byHand;
        try (Stream<Path> sources = Files.walk(Path.of("src/main/java"))) {
            byHand = sources.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            return ATHLETE_KEY_BY_HAND.matcher(Files.readString(path)).find();
                        } catch (IOException unreadable) {
                            throw new IllegalStateException(unreadable);
                        }
                    })
                    .map(Path::toString)
                    .toList();
        }
        assertThat(byHand).isEmpty();
        assertThat(ATHLETE_KEY_BY_HAND.matcher("limiter.tryConsume(\"chat:user:\" + id, 3, DAY)").find())
                .as("la guardia vede la forma che rifiuta").isTrue();
    }

    /**
     * E uno sconosciuto si conta per rete, mai per indirizzo esatto: un IPv6 è un /64 intero, e un
     * indirizzo esatto è un secchio nuovo a ogni richiesta - tentativi senza fine e chiavi nuove che
     * cacciano quelle degli altri. La regola c'era; la GET di verifica del webhook Strava contava
     * ancora {@code ips.resolve(request)} (scan, giro 4).
     */
    private static final Pattern EXACT_ADDRESS =
            Pattern.compile("tryConsume\\([^;]*\\+\\s*ips\\.resolve\\(");

    @Test
    @DisplayName("nessun limite degli sconosciuti sull'indirizzo esatto")
    void strangersAreCountedByNetwork() throws IOException {
        List<String> exact;
        try (Stream<Path> sources = Files.walk(Path.of("src/main/java"))) {
            exact = sources.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            return EXACT_ADDRESS.matcher(Files.readString(path)).find();
                        } catch (IOException unreadable) {
                            throw new IllegalStateException(unreadable);
                        }
                    })
                    .map(Path::toString)
                    .toList();
        }
        assertThat(exact).as("usa ClientIpResolver.networkOf(ips.resolve(request))").isEmpty();
        assertThat(EXACT_ADDRESS.matcher("rateLimiter.tryConsume(\"x:\" + ips.resolve(request), 60, M)").find())
                .as("la guardia vede la forma che rifiuta").isTrue();
        assertThat(EXACT_ADDRESS.matcher("rateLimiter.tryConsume(\"x:\" + source, 60, M)").find())
                .as("e lascia passare la rete").isFalse();
        assertThat(EXACT_ADDRESS.matcher(
                "rateLimiter.tryConsume(\"x:\" + ClientIpResolver.networkOf(ips.resolve(request)), 60, M)").find())
                .as("anche calcolata sul posto").isFalse();
    }
}
