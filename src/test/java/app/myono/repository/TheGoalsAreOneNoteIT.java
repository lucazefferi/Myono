package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.MemorySource;

/**
 * La frase sugli obiettivi è una nota sola, l'ultima (scan, giri 5 e 6).
 *
 * <p>{@code replaceTheOne} toglie la nota {@code PROFILE} di prima e scrive quella nuova in una
 * transazione sola, dopo la chiamata che l'ha trasformata in vettore: le note dell'atleta restano, e
 * quelle di un altro atleta non si toccano.
 */
@SpringBootTest
@RequiresDocker
class TheGoalsAreOneNoteIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AiMemoryRepository memories;
    @Autowired
    private PlatformTransactionManager transactions;

    @Test
    @DisplayName("la frase nuova sostituisce la vecchia, e nient'altro cambia")
    void theNewSentenceReplacesTheOld() {
        UUID athlete = ItUsers.insert(jdbc, "obiettivi-una");
        UUID other = ItUsers.insert(jdbc, "obiettivi-altro");
        float[] vector = new float[1536];
        Arrays.fill(vector, 0.1f);
        memories.save(UUID.randomUUID(), athlete, "Maratona a marzo", vector, MemorySource.PROFILE);
        memories.save(UUID.randomUUID(), athlete, "Ginocchio destro", vector, MemorySource.CHAT_NOTE);
        memories.save(UUID.randomUUID(), other, "Hyrox a maggio", vector, MemorySource.PROFILE);

        memories.replaceTheOne(UUID.randomUUID(), athlete, "Mezza a febbraio", vector, MemorySource.PROFILE);

        assertThat(jdbc.queryForList(
                "SELECT source || ':' || content FROM ai_memory WHERE user_id = ? ORDER BY source",
                String.class, athlete))
                .containsExactly("CHAT_NOTE:Ginocchio destro", "PROFILE:Mezza a febbraio");
        assertThat(jdbc.queryForList("SELECT content FROM ai_memory WHERE user_id = ?", String.class, other))
                .as("gli obiettivi di un altro atleta non si toccano")
                .containsExactly("Hyrox a maggio");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    /**
     * Due «Analizza» insieme, un doppio clic: la seconda arriva mentre la prima non ha ancora
     * chiuso. Senza il lucchetto la seconda cancellava la riga vecchia, già tolta, non vedeva quella
     * nuova della prima, e ne scriveva un'altra: due note degli obiettivi (giro 7).
     */
    @Test
    @DisplayName("due sostituzioni insieme lasciano una nota sola, l'ultima")
    void twoAtOnceLeaveOne() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "obiettivi-insieme");
        float[] vector = new float[1536];
        Arrays.fill(vector, 0.1f);
        memories.save(UUID.randomUUID(), athlete, "Maratona a marzo", vector, MemorySource.PROFILE);
        TransactionTemplate open = new TransactionTemplate(transactions);
        CountDownLatch firstInside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService two = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = two.submit(() -> open.executeWithoutResult(status -> {
                memories.replaceTheOne(UUID.randomUUID(), athlete, "Mezza a febbraio", vector,
                        MemorySource.PROFILE);
                firstInside.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(firstInside.await(10, TimeUnit.SECONDS)).isTrue();
            Future<?> second = two.submit(() -> memories.replaceTheOne(UUID.randomUUID(), athlete,
                    "Hyrox a maggio", vector, MemorySource.PROFILE));
            // Il tempo perché la seconda arrivi al lucchetto, o alla riga che la prima ha tolto.
            Thread.sleep(500);
            release.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            two.shutdownNow();
        }

        assertThat(jdbc.queryForList(
                "SELECT content FROM ai_memory WHERE user_id = ? AND source = 'PROFILE'", String.class, athlete))
                .containsExactly("Hyrox a maggio");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
