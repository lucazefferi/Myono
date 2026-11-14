package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Due cambi della password controllati sulla stessa password vecchia: ne scrive uno solo (14/11, revisione del lotto B).
 *
 * <p>Il confronto con l'impronta controllata stava in Java, dopo una lettura della riga senza lucchetto: in READ
 * COMMITTED le due richieste leggevano tutte e due l'impronta vecchia e scrivevano tutte e due. Qui le due transazioni
 * si intrecciano: la prima scrive e aspetta, la seconda aspetta il lucchetto della riga, rilegge e non cambia niente.
 */
@SpringBootTest
@RequiresDocker
class APasswordIsWrittenOverTheCheckedOneIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserAccountRepository users;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    @DisplayName("la seconda scrittura, controllata sulla stessa impronta, aspetta la prima e non cambia niente")
    void theSecondChangeFindsTheFirst() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "password-due");
        String checked = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, athlete);
        TransactionTemplate inOne = new TransactionTemplate(transactions);
        CountDownLatch firstWrote = new CountDownLatch(1);
        CountDownLatch letFirstCommit = new CountDownLatch(1);
        ExecutorService two = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = two.submit(() -> inOne.execute(status -> {
                int rows = users.replacePasswordHash(athlete, checked, "{bcrypt}dal-telefono");
                firstWrote.countDown();
                await(letFirstCommit);
                return rows;
            }));
            assertThat(firstWrote.await(10, TimeUnit.SECONDS)).isTrue();
            Future<Integer> second = two.submit(() -> inOne.execute(
                    status -> users.replacePasswordHash(athlete, checked, "{bcrypt}dal-computer")));
            Thread.sleep(300);
            assertThat(second.isDone()).as("la seconda aspetta il lucchetto della riga").isFalse();
            letFirstCommit.countDown();

            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(1);
            assertThat(second.get(10, TimeUnit.SECONDS)).as("la seconda trova l'impronta della prima").isZero();
            assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, athlete))
                    .isEqualTo("{bcrypt}dal-telefono");
        } finally {
            letFirstCommit.countDown();
            two.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
