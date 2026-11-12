package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * Due «Elimina l'account» davvero insieme: tutti e due arrivano all'accesso, nessuno a «Qualcosa è andato
 * storto» (taglio 9, D8 con la critica E10, 27/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> Se tutte e due le richieste passavano la password prima che la prima chiudesse, tutte e
 * due arrivavano alla cancellazione della riga {@code users}: la seconda aspettava la prima sul lucchetto,
 * poi Hibernate trovava zero righe ({@code StaleStateException}) e l'atleta leggeva il 500 dopo una
 * cancellazione riuscita, cioè pensava che non fosse andata. Ora la riga si cancella con una
 * {@code DELETE} che conta, e zero è «già fatto».
 *
 * <p>Costruita per non bloccarsi: la prima chiude quando la seconda aspetta sul lucchetto
 * ({@code pg_stat_activity}) o ha già finito.
 */
@SpringBootTest
@RequiresDocker
class TwoDeletionsOfOneAccountIT extends DatabaseIntegrationTestBase {

    private static final String PASSWORD = "Allenamento-di-prova-3";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private GdprService gdpr;
    @Autowired private PasswordEncoder passwords;

    @Test
    @DisplayName("la seconda aspetta la prima e finisce senza errore; l'account non c'è più")
    void bothLand() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "due-cancellazioni");
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", passwords.encode(PASSWORD), athlete);

        CountDownLatch deleted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<Object> first = threads.submit(() -> transactions.execute(status -> {
                Object outcome = gdpr.deleteAccount(athlete, PASSWORD);
                deleted.countDown();
                await(release);
                return outcome;
            }));
            assertThat(deleted.await(20, TimeUnit.SECONDS)).as("la prima ha cancellato").isTrue();
            Future<Object> second = threads.submit(() -> (Object) gdpr.deleteAccount(athlete, PASSWORD));
            long until = System.currentTimeMillis() + 20_000;
            while (!second.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            release.countDown();
            first.get(20, TimeUnit.SECONDS);
            // Sul codice di prima: ExecutionException, con la StaleStateException di Hibernate dentro.
            second.get(20, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, athlete))
                .isZero();
    }

    private boolean aTransactionWaitsOnALock() {
        Integer waiting = jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE wait_event_type = 'Lock' AND datname = current_database()
                """, Integer.class);
        return waiting != null && waiting > 0;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
