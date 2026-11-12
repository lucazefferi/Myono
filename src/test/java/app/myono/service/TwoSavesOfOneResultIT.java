package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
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
import app.myono.dto.RaceResultForm;

/**
 * «Salva com'è andata» premuto due volte su una gara senza risultato: due salvataggi, nessuna pagina
 * d'errore (taglio 8, D10, 27/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> {@code record} guardava «c'è già un risultato?» e, se no, ne creava uno: due richieste
 * insieme - il doppio tocco senza script, anche da «Gare, eventi e obiettivi» - leggevano tutte e due «non
 * c'è», e il secondo {@code INSERT} urtava {@code uq_athlete_results_event}: la prima aveva salvato, e
 * l'atleta vedeva un errore sopra al salvataggio riuscito.
 *
 * <p><b>Ora</b> la riga si prende con {@code AthleteResultRepository.claim}, {@code INSERT … ON CONFLICT
 * (event_id) DO NOTHING}: la seconda transazione aspetta la prima sul vincolo, non scrive niente, e poi
 * scrive i numeri sulla riga della prima.
 *
 * <p><b>Costruita perché non si blocchi e perché sia rossa sul codice di prima</b> (critica al piano, E8):
 * il servizio vero, ogni salvataggio nella sua transazione; la seconda su un thread con un tempo massimo; la
 * prima chiude quando la seconda aspetta davvero sul lucchetto ({@code pg_stat_activity}) o ha già finito,
 * mai dopo un'attesa scelta a occhio. Sul codice di prima l'{@code INSERT} di JPA parte al commit: la
 * seconda legge «non c'è» mentre la prima è ancora aperta, finisce, e la prima al commit urta il vincolo.
 */
@SpringBootTest
@RequiresDocker
class TwoSavesOfOneResultIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private AthleteResultService results;

    @Test
    @DisplayName("due salvataggi insieme sulla stessa gara: tutti e due riescono, e la riga è una")
    void twoAtOnce() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "risultato-doppio");
        UUID race = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'RACE', ?)",
                race, athlete, LocalDate.now().minusDays(3), "Mezza di Verona");
        RaceResultForm first = new RaceResultForm("1", "47", "00", "21,1", "150", "", "");
        RaceResultForm second = new RaceResultForm("1", "46", "30", "21,1", "151", "", "");

        CountDownLatch firstWrote = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<AthleteResultService.Outcome> one = threads.submit(() -> transactions.execute(status -> {
                AthleteResultService.Outcome outcome = results.record(athlete, race, first);
                firstWrote.countDown();
                await(release);
                return outcome;
            }));
            assertThat(firstWrote.await(20, TimeUnit.SECONDS)).isTrue();
            Future<AthleteResultService.Outcome> two = threads.submit(() -> transactions.execute(
                    status -> results.record(athlete, race, second)));
            long until = System.currentTimeMillis() + 20_000;
            while (!two.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            release.countDown();
            assertThat(one.get(20, TimeUnit.SECONDS)).isEqualTo(AthleteResultService.Outcome.WRITTEN);
            assertThat(two.get(20, TimeUnit.SECONDS)).isEqualTo(AthleteResultService.Outcome.WRITTEN);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_results WHERE event_id = ?",
                Integer.class, race)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT duration_s FROM athlete_results WHERE event_id = ?",
                Integer.class, race)).as("i numeri dell'ultimo salvataggio").isEqualTo(3600 + 46 * 60 + 30);
    }

    @Test
    @DisplayName("uno dopo l'altro: la seconda volta corregge la stessa riga")
    void oneAfterTheOther() {
        UUID athlete = ItUsers.insert(jdbc, "risultato-due-volte");
        UUID race = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'TEST', ?)",
                race, athlete, LocalDate.now().minusDays(1), "Test 5000");

        transactions.executeWithoutResult(status -> results.record(athlete, race,
                new RaceResultForm("", "19", "40", "5", "", "", "")));
        transactions.executeWithoutResult(status -> results.record(athlete, race,
                new RaceResultForm("", "19", "35", "5", "", "", "")));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_results WHERE event_id = ?",
                Integer.class, race)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT duration_s FROM athlete_results WHERE event_id = ?",
                Integer.class, race)).isEqualTo(19 * 60 + 35);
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
