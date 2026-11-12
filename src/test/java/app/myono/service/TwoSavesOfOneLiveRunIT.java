package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.SportType;

/**
 * «Salva allenamento» premuto due volte, o mandato di nuovo dopo una rete caduta, fa una corsa sola (lotto 1 dei moduli in
 * esecuzione, 10/10): la chiave del telefono e l'indice unico {@code (user_id, client_key)} di V158.
 *
 * <p>Perche' una rilettura in una transazione nuova e non {@code INSERT ... ON CONFLICT DO NOTHING}, la forma di
 * {@code src/main/java/app/myono/repository/CLAUDE.md}: la seduta e l'allenamento dello storico si scrivono insieme,
 * con l'entita' e la fusione con l'orologio di sempre ({@code InAppWorkoutHistory}), e un {@code INSERT} a mano
 * salterebbe l'una e l'altra. Il
 * secondo invio, che urta l'indice, ha la transazione abortita da PostgreSQL e rilegge in una nuova. Qui due invii
 * insieme, su thread veri, piu' volte: una seduta e un allenamento ogni volta.
 */
@SpringBootTest
@RequiresDocker
class TwoSavesOfOneLiveRunIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LiveWorkoutService live;

    private static LiveWorkoutService.LiveRun run(UUID key) {
        Instant start = Instant.now().minus(70, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        return new LiveWorkoutService.LiveRun(key, SportType.RUNNING, start, start.plusSeconds(3600), 3000, 10_000, 1,
                Instant.now(), false);
    }

    private int count(String table, UUID athlete) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE user_id = ?", Integer.class, athlete);
    }

    @Test
    @DisplayName("lo stesso invio due volte, una dopo l'altra: la stessa seduta, scritta una volta")
    void oneAfterTheOther() {
        UUID athlete = ItUsers.insert(jdbc, "twice-" + UUID.randomUUID());
        LiveWorkoutService.LiveRun sent = run(UUID.randomUUID());

        UUID first = live.save(athlete, sent, Instant.now(), Locale.ITALIAN).sessionId();
        UUID again = live.save(athlete, sent, Instant.now(), Locale.ITALIAN).sessionId();

        assertThat(again).isEqualTo(first);
        assertThat(count("workout_sessions", athlete)).isEqualTo(1);
        assertThat(count("activities", athlete)).isEqualTo(1);
    }

    @Test
    @DisplayName("due invii nello stesso istante: una seduta e un allenamento, e tutti e due rispondono con quella")
    void twoAtOnce() throws Exception {
        ExecutorService phones = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                UUID athlete = ItUsers.insert(jdbc, "at-once-" + UUID.randomUUID());
                LiveWorkoutService.LiveRun sent = run(UUID.randomUUID());
                CountDownLatch go = new CountDownLatch(1);
                List<Future<UUID>> answers = new ArrayList<>();
                for (int phone = 0; phone < 2; phone++) {
                    answers.add(phones.submit(() -> {
                        go.await(10, TimeUnit.SECONDS);
                        return live.save(athlete, sent, Instant.now(), Locale.ITALIAN).sessionId();
                    }));
                }
                go.countDown();
                UUID one = answers.get(0).get(20, TimeUnit.SECONDS);
                UUID other = answers.get(1).get(20, TimeUnit.SECONDS);

                assertThat(one).isNotNull().isEqualTo(other);
                assertThat(count("workout_sessions", athlete)).isEqualTo(1);
                assertThat(count("activities", athlete)).isEqualTo(1);
            }
        } finally {
            phones.shutdownNow();
        }
    }

    @Test
    @DisplayName("la stessa chiave da due atlete sono due corse: la chiave conta per atleta")
    void theKeyIsPerAthlete() {
        UUID one = ItUsers.insert(jdbc, "one-" + UUID.randomUUID());
        UUID other = ItUsers.insert(jdbc, "other-" + UUID.randomUUID());
        LiveWorkoutService.LiveRun sent = run(UUID.randomUUID());

        UUID hers = live.save(one, sent, Instant.now(), Locale.ITALIAN).sessionId();
        UUID theirs = live.save(other, sent, Instant.now(), Locale.ITALIAN).sessionId();

        assertThat(theirs).isNotEqualTo(hers);
        assertThat(count("workout_sessions", one)).isEqualTo(1);
        assertThat(count("workout_sessions", other)).isEqualTo(1);
    }
}
