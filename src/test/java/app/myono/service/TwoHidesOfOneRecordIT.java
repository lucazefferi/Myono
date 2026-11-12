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
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * La X di un record calcolato premuta due volte: una riga sola, nessuna pagina d'errore (taglio 8, D8,
 * 27/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> {@code forget} guardava «l'ha già tolto?» e, se no, salvava: due richieste insieme - senza
 * script la X non chiede, e il doppio tocco parte due volte - leggevano tutte e due «no», e il secondo
 * {@code INSERT} urtava l'indice unico {@code idx_athlete_hidden_records_one}: una pagina d'errore.
 *
 * <p><b>Ora</b> {@code HiddenRecordRepository.hideOnce}, {@code INSERT … ON CONFLICT DO NOTHING}: la seconda
 * aspetta la prima sull'indice e non scrive niente. Costruita come {@link TwoSavesOfOneResultIT}: il servizio
 * vero, la seconda su un thread con un tempo massimo, la prima che chiude quando la seconda aspetta sul
 * lucchetto o ha finito - sul codice di prima la seconda finisce, e la prima al commit urta l'indice. Il nome
 * con le maiuscole e gli spazi diversi: l'indice è su {@code lower(btrim(label))}.
 */
@SpringBootTest
@RequiresDocker
class TwoHidesOfOneRecordIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private HistoryAndRecordsService history;

    @Test
    @DisplayName("due X insieme sullo stesso record calcolato: tutte e due riescono, e la riga è una")
    void twoAtOnce() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "record-tolto-doppio");
        CountDownLatch firstWrote = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> one = threads.submit(() -> transactions.executeWithoutResult(status -> {
                history.forget(athlete, null, "gym", "Panca piana");
                firstWrote.countDown();
                await(release);
            }));
            assertThat(firstWrote.await(20, TimeUnit.SECONDS)).isTrue();
            Future<?> two = threads.submit(() -> transactions.executeWithoutResult(
                    status -> history.forget(athlete, null, "gym", " panca PIANA ")));
            long until = System.currentTimeMillis() + 20_000;
            while (!two.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            release.countDown();
            one.get(20, TimeUnit.SECONDS);
            two.get(20, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_hidden_records WHERE user_id = ?",
                Integer.class, athlete)).isEqualTo(1);
    }

    @Test
    @DisplayName("uno dopo l'altro: la seconda X non scrive una seconda riga, e non è un errore")
    void oneAfterTheOther() {
        UUID athlete = ItUsers.insert(jdbc, "record-tolto-due-volte");

        transactions.executeWithoutResult(status -> history.forget(athlete, null, "run", "5k"));
        transactions.executeWithoutResult(status -> history.forget(athlete, null, "run", "5k"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_hidden_records WHERE user_id = ?",
                Integer.class, athlete)).isEqualTo(1);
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
