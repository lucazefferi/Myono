package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.exception.ServerBusyException;
import app.myono.util.RateLimiter;

/**
 * Il BCrypt uno alla volta, con due secondi di attesa al più, e una rete sola in fila (14/11).
 *
 * <p>Prima ogni richiesta calcolava il suo BCrypt da 0,3 secondi insieme a tutte le altre, e una manciata di accessi in
 * parallelo teneva occupati i due core: l'applicazione rispondeva a fatica a chi era già dentro. Provato con un
 * calcolo finto che si ferma finché la prova non lo lascia andare, così il posto è occupato quanto serve.
 */
class OnePasswordIsHashedAtATimeTest {

    private final ExecutorService threads = Executors.newFixedThreadPool(4);
    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch started = new CountDownLatch(1);
    private final AtomicInteger running = new AtomicInteger();
    private final AtomicInteger mostAtOnce = new AtomicInteger();

    /** Un calcolo che entra, segna quanti ce ne sono insieme, e aspetta il via della prova. */
    private final PasswordEncoder slow = new PasswordEncoder() {
        @Override
        public String encode(CharSequence raw) {
            return "hash";
        }

        @Override
        public boolean matches(CharSequence raw, String encoded) {
            mostAtOnce.accumulateAndGet(running.incrementAndGet(), Math::max);
            started.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            }
            running.decrementAndGet();
            return true;
        }
    };

    @AfterEach
    void stop() {
        release.countDown();
        threads.shutdownNow();
    }

    private BoundedPasswordEncoder bounded(Duration wait, Supplier<String> network) {
        return new BoundedPasswordEncoder(slow, new java.util.concurrent.Semaphore(1, true), wait, network, new RateLimiter());
    }

    @Test
    @DisplayName("con il posto occupato, chi arriva aspetta al più l'attesa e poi è «occupato»")
    void aSecondHashWaitsThenIsRefused() throws Exception {
        BoundedPasswordEncoder encoder = bounded(Duration.ofMillis(200), () -> null);
        Future<Boolean> first = threads.submit(() -> encoder.matches("a", "x"));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        long before = System.nanoTime();
        assertThatThrownBy(() -> encoder.matches("b", "x")).isInstanceOf(ServerBusyException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - before)).isGreaterThanOrEqualTo(Duration.ofMillis(150));

        release.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(mostAtOnce).as("mai due calcoli insieme").hasValue(1);
        assertThat(encoder.matches("c", "x")).as("liberato il posto, il prossimo passa").isTrue();
    }

    @Test
    @DisplayName("la stessa rete ha un calcolo in fila: il secondo è rifiutato subito, un'altra rete aspetta")
    void oneInLinePerNetwork() throws Exception {
        ThreadLocal<String> network = ThreadLocal.withInitial(() -> "203.0.113.7");
        BoundedPasswordEncoder encoder = bounded(Duration.ofSeconds(5), network::get);
        Future<Boolean> first = threads.submit(() -> encoder.matches("a", "x"));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        long before = System.nanoTime();
        assertThatThrownBy(() -> encoder.matches("b", "x")).isInstanceOf(ServerBusyException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - before)).as("subito, senza aspettare il posto")
                .isLessThan(Duration.ofSeconds(1));

        Future<Boolean> other = threads.submit(() -> {
            network.set("198.51.100.4");
            return encoder.matches("c", "x");
        });
        Thread.sleep(100);
        assertThat(other).as("un'altra rete aspetta il suo turno").isNotDone();
        release.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(other.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(encoder.matches("d", "x")).as("finito il suo, la rete torna a calcolare").isTrue();
    }

    @Test
    @DisplayName("leggere i parametri dell'impronta non prende il posto")
    void upgradeEncodingDoesNotWait() throws Exception {
        BoundedPasswordEncoder encoder = bounded(Duration.ofMillis(50), () -> null);
        threads.submit(() -> encoder.matches("a", "x"));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(encoder.upgradeEncoding("{bcrypt}x")).isFalse();
    }
}
