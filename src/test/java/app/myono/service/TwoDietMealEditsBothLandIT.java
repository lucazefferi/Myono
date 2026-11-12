package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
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
 * Due modifiche a due pasti della stessa scheda alimentare, nello stesso istante, restano tutte e due
 * (taglio 6, D7b, 26/09).
 *
 * <p><b>Prima.</b> {@code DietPlanStore.updateMeal} legge il JSON della scheda, cambia un pasto e lo
 * riscrive intero. Due modifiche - la colazione in una scheda del browser, il pranzo in un'altra -
 * leggevano la stessa scheda, e la seconda a chiudere rimetteva la colazione com'era: una modifica
 * persa senza una parola, sotto «Pasto aggiornato.». Letto nel codice; qui le due transazioni
 * intrecciate davvero, su PostgreSQL, sul servizio vero.
 *
 * <p>La prima legge e cambia, e aspetta; la seconda parte; la prima chiude. Con il lucchetto la seconda
 * aspetta sul {@code FOR UPDATE} e legge la scheda già cambiata: per questo il filo principale non
 * aspetta la seconda prima di lasciar chiudere la prima (si bloccherebbe per sempre, critica del
 * server E6), e la seconda si aspetta con un tempo massimo.
 *
 * <p><b>Senza un tempo scelto a occhio</b> (verifica delle prove, V3, 26/09): prima la prima chiudeva dopo
 * {@code Thread.sleep(700)}, e su una macchina lenta la seconda, senza lucchetto, poteva non aver ancora
 * letto - leggeva la colazione già scritta e la prova restava verde anche senza lucchetto. Ora la prima
 * chiude quando la seconda o aspetta davvero su un lucchetto ({@code pg_stat_activity}), o ha già finito:
 * nel primo caso le due modifiche restano, nel secondo il lucchetto non c'era e la colazione si scrive sopra
 * al pranzo. <b>E con un'altra atleta</b>, con una scheda più nuova: il lucchetto che dimenticasse
 * l'atleta nella query prenderebbe la sua, e la modifica di questa sarebbe «la scheda è cambiata».
 */
@SpringBootTest
@RequiresDocker
class TwoDietMealEditsBothLandIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private DietPlanStore store;

    @Test
    @DisplayName("la colazione e il pranzo cambiati insieme: nella scheda ci sono tutti e due")
    void bothEditsLand() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "dieta");
        jdbc.update("""
                INSERT INTO diet_plans (id, user_id, plan_json, kcal, source, created_at)
                VALUES (?, ?, ?, 2000, 'SCANNED', '2026-09-20T08:15:30.123456Z')
                """, UUID.randomUUID(), athlete, """
                {"meals":[
                  {"day":"MONDAY","name":"Colazione","at":"07:30","dishes":[{"food":"Avena","amount":"80 g"}]},
                  {"day":"MONDAY","name":"Pranzo","at":"13:00","dishes":[{"food":"Riso","amount":"100 g"}]}]}
                """);
        UUID other = ItUsers.insert(jdbc, "dieta-altra");
        jdbc.update("""
                INSERT INTO diet_plans (id, user_id, plan_json, kcal, source, created_at)
                VALUES (?, ?, ?, 1800, 'SCANNED', '2026-09-25T10:00:00Z')
                """, UUID.randomUUID(), other, """
                {"meals":[{"day":"MONDAY","name":"Colazione","at":"08:00","dishes":[{"food":"Yogurt","amount":"150 g"}]}]}
                """);
        String theirs = jdbc.queryForObject("SELECT plan_json FROM diet_plans WHERE user_id = ?", String.class, other);
        String shown = store.current(athlete).writtenAt().toString();
        assertThat(Instant.parse(shown)).isEqualTo(Instant.parse("2026-09-20T08:15:30.123456Z"));

        CountDownLatch firstRead = new CountDownLatch(1);
        CountDownLatch mayClose = new CountDownLatch(1);
        ExecutorService first = Executors.newSingleThreadExecutor();
        ExecutorService second = Executors.newSingleThreadExecutor();
        try {
            Future<String> breakfast = first.submit(() -> transactions.execute(status -> {
                String key = store.updateMeal(athlete, shown, "MONDAY", 0, "Colazione",
                        "", List.of("Pane integrale"), List.of("60 g"));
                firstRead.countDown();
                await(mayClose);
                return key;
            }));
            await(firstRead);
            Future<String> lunch = second.submit(() -> store.updateMeal(athlete, shown, "MONDAY", 1,
                    "Pranzo", "", List.of("Farro"), List.of("90 g")));
            // La seconda è arrivata al lucchetto, o - senza - ha già scritto e chiuso.
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!lunch.isDone() && !someoneWaitsOnALock() && System.nanoTime() < until) {
                Thread.onSpinWait();
            }
            mayClose.countDown();

            assertThat(breakfast.get(10, TimeUnit.SECONDS)).isNull();
            assertThat(lunch.get(10, TimeUnit.SECONDS)).as("la seconda aspetta e passa, non fallisce").isNull();
        } finally {
            first.shutdownNow();
            second.shutdownNow();
        }

        String plan = jdbc.queryForObject("SELECT plan_json FROM diet_plans WHERE user_id = ?", String.class, athlete);
        assertThat(plan).as("la colazione cambiata dalla prima").contains("Pane integrale")
                .as("e il pranzo cambiato dalla seconda").contains("Farro");
        assertThat(jdbc.queryForObject("SELECT plan_json FROM diet_plans WHERE user_id = ?", String.class, other))
                .as("la scheda dell'altra atleta non si tocca").isEqualTo(theirs);
    }

    /** Una connessione di questo database che aspetta un lucchetto: la seconda modifica, sul FOR UPDATE. */
    private boolean someoneWaitsOnALock() {
        Integer waiting = jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE datname = current_database() AND wait_event_type = 'Lock' AND query ILIKE '%diet_plans%'
                """, Integer.class);
        return waiting != null && waiting > 0;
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
