package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.DailyCheckInForm;
import app.hybrx.repository.DailyCheckInRepository;

/**
 * Le stesse parole del check-up si leggono una volta, anche con due salvataggi nello stesso istante
 * (taglio 7, D9 b, 26/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> Ogni salvataggio con «Tue considerazioni» pagava una lettura, anche con le stesse parole;
 * senza script un doppio tocco sono due POST a 150 ms, e tutti e due pagavano. Il piano correggeva
 * leggendo la riga prima dell'upsert: in READ COMMITTED i due POST leggono tutti e due la riga vecchia
 * prima che l'altro chiuda, e le letture pagate restano due (critica del server, E3).
 *
 * <p><b>Ora.</b> L'upsert scrive i numeri e prende il lucchetto della riga; le parole le scrive un
 * {@code UPDATE ... WHERE feedback IS DISTINCT FROM :f}, e si legge solo se quella riga è cambiata. La
 * seconda transazione aspetta sull'upsert della prima, poi trova le parole già scritte e aggiorna zero
 * righe. Il servizio è quello vero, costruito qui con il repository e l'orologio veri e le note finte:
 * ogni salvataggio nella sua transazione, come fa {@code @Transactional}.
 */
@SpringBootTest
@RequiresDocker
class TheSameWordsAreReadOnceIT extends DatabaseIntegrationTestBase {

    private static final String WORDS = "Il ginocchio destro fa male da due settimane quando scendo le scale";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private DailyCheckInRepository repository;
    @Autowired private AthleteClock clock;

    @Test
    @DisplayName("uno dopo l'altro: le stesse parole una lettura, parole nuove un'altra")
    void oneAfterTheOther() {
        UUID athlete = ItUsers.insert(jdbc, "checkup-parole");
        SelfReportNotes notes = mock(SelfReportNotes.class);
        DailyCheckInService service = new DailyCheckInService(repository, clock, notes);

        transactions.executeWithoutResult(status -> service.saveToday(athlete, form(3, WORDS)));
        transactions.executeWithoutResult(status -> service.saveToday(athlete, form(4, WORDS)));
        verify(notes, times(1)).readAndRemember(athlete, WORDS, "check-up");

        transactions.executeWithoutResult(status -> service.saveToday(athlete, form(4, WORDS + ", e la caviglia")));
        verify(notes, times(2)).readAndRemember(eq(athlete), any(), eq("check-up"));

        assertThat(jdbc.queryForObject("SELECT sleep_quality FROM daily_check_ins WHERE user_id = ?",
                Integer.class, athlete)).as("i numeri si scrivono comunque").isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT feedback FROM daily_check_ins WHERE user_id = ?",
                String.class, athlete)).isEqualTo(WORDS + ", e la caviglia");
    }

    @Test
    @DisplayName("due salvataggi nello stesso istante, le stesse parole su un giorno nuovo: una lettura")
    void twoAtOnce() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "checkup-doppio");
        SelfReportNotes notes = mock(SelfReportNotes.class);
        DailyCheckInService service = new DailyCheckInService(repository, clock, notes);
        CountDownLatch firstSaved = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = threads.submit(() -> transactions.executeWithoutResult(status -> {
                service.saveToday(athlete, form(3, WORDS));
                firstSaved.countDown();
                await(release);
            }));
            assertThat(firstSaved.await(20, TimeUnit.SECONDS)).isTrue();
            Future<?> second = threads.submit(() -> transactions.executeWithoutResult(
                    status -> service.saveToday(athlete, form(3, WORDS))));
            // La prima chiude quando la seconda aspetta davvero sul lucchetto, o ha già finito: mai dopo
            // un tempo scelto a occhio (la lezione di TwoDietMealEditsBothLandIT).
            long until = System.currentTimeMillis() + 20_000;
            while (!second.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            release.countDown();
            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }

        verify(notes, times(1)).readAndRemember(athlete, WORDS, "check-up");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM daily_check_ins WHERE user_id = ?",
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

    private static DailyCheckInForm form(int sleep, String feedback) {
        DailyCheckInForm form = new DailyCheckInForm();
        form.setSleepQuality(sleep);
        form.setFatigueLevel(2);
        form.setSorenessLevel(1);
        form.setStressLevel(2);
        form.setMotivationLevel(4);
        form.setFeedback(feedback);
        return form;
    }
}
