package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un database lento rende lento {@code /healthz}, non tutta l'applicazione.
 *
 * <p><b>Scan S-098.</b> Il controllo faceva la query dentro un metodo {@code synchronized}: su JDK 21
 * un thread virtuale che aspetta un monitor blocca il suo thread portante, e con il database lento
 * bastavano poche chiamate anonime - tante quante i portanti, più due - perché ogni altra richiesta
 * dell'applicazione aspettasse secondi per partire. Misurato: 4,2 s con 4 portanti. È la forma che
 * S-054 aveva tolto da {@code AiBudgetGuard}. La prova la rifà con il controller vero e thread
 * virtuali veri: il tempo che conta è quello di un lavoro estraneo, non quello del controllo.
 */
class TheHealthCheckDoesNotStallTheAppTest {

    /** How long the fake database takes to refuse a connection: a pool that is out of them. */
    private static final long SLOW_MS = 1_500;

    @Test
    @DisplayName("con il database lento, le chiamate a /healthz non fermano un lavoro estraneo")
    void aSlowDatabaseDoesNotPinEveryCarrier() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        DataSource slow = (DataSource) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {DataSource.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getConnection")) {
                        asked.incrementAndGet();
                        Thread.sleep(SLOW_MS);
                        throw new SQLException("no connection available");
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        ReadinessController controller = new ReadinessController(slow, Clock.systemUTC());

        int carriers = Runtime.getRuntime().availableProcessors();
        List<Thread> callers = new ArrayList<>();
        for (int i = 0; i < carriers + 2; i++) {
            callers.add(Thread.ofVirtual().start(controller::ready));
        }
        Thread.sleep(300);

        long before = System.nanoTime();
        Thread unrelated = Thread.ofVirtual().start(() -> { });
        unrelated.join();
        long waitedMs = (System.nanoTime() - before) / 1_000_000;
        for (Thread caller : callers) {
            caller.join();
        }

        assertThat(waitedMs).as("un lavoro estraneo ha aspettato %d ms per partire", waitedMs)
                .isLessThan(500);
        assertThat(asked.get()).as("chi arriva mentre il controllo è in corso non rifà la query")
                .isEqualTo(1);
    }
}
