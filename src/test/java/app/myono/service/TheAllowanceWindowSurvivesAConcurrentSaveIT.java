package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.Accent;
import app.myono.repository.UserAccountRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La finestra delle 25 domande resta aperta anche se nello stesso istante si salva l'account.
 *
 * <p><b>Scan S-101.</b> La finestra si apriva modificando l'entità, e un salvataggio dell'account
 * riscriveva la riga intera: un cambio di tavolozza letto un attimo prima dell'apertura, e scritto un
 * attimo dopo, rimetteva la finestra di prima. La domanda dopo ne apriva una nuova, e le righe già
 * spese non contavano più. Qui le due transazioni intrecciate davvero, su PostgreSQL: il cambio di
 * tavolozza legge la riga, la finestra si apre e si salva, il cambio di tavolozza si salva. (Fino al
 * 03/10 era il tema chiaro: uscito lui, un cambio di tema non scrive più niente, e la prova sarebbe
 * stata vuota.)
 */
@SpringBootTest
@RequiresDocker
class TheAllowanceWindowSurvivesAConcurrentSaveIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private UserAccountRepository users;
    @Autowired private AthleteClock clock;

    @Test
    @DisplayName("un cambio di tavolozza letto prima dell'apertura non chiude la finestra")
    void aConcurrentSaveDoesNotCloseTheWindow() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "finestra-" + UUID.randomUUID());
        CountDownLatch read = new CountDownLatch(1);
        CountDownLatch opened = new CountDownLatch(1);
        ExecutorService other = Executors.newSingleThreadExecutor();
        try {
            Future<?> paletteChange = other.submit(() -> transactions.executeWithoutResult(status -> {
                var account = users.findById(athlete).orElseThrow();
                read.countDown();
                await(opened);
                account.setPreferredAccent(Accent.ATOMIC);
            }));
            await(read);

            Instant windowOpened = clock.allowanceWindowStart(athlete);
            opened.countDown();
            paletteChange.get(10, TimeUnit.SECONDS);

            Timestamp stored = jdbc.queryForObject(
                    "SELECT ai_allowance_from FROM users WHERE id = ?", Timestamp.class, athlete);
            assertThat(stored).as("la finestra dopo il salvataggio della tavolozza").isNotNull();
            // The database rounds to the microsecond: truncating both sides failed when that crossed a millisecond.
            assertThat(stored.toInstant()).isCloseTo(windowOpened, within(1, ChronoUnit.MILLIS));
            assertThat(jdbc.queryForObject("SELECT preferred_accent FROM users WHERE id = ?", String.class, athlete))
                    .as("e la tavolozza è salvata").isEqualToIgnoringCase("atomic");
        } finally {
            other.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
