package app.hybrx.service;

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

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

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
            // Il tempo di arrivare al lucchetto, o - senza - di scrivere e chiudere.
            Thread.sleep(700);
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
