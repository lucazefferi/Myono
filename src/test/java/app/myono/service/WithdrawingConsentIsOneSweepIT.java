package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.CountedStatements;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * Ritirare il consenso agli allenamenti del telefono costa lo stesso con dieci allenamenti o con mille
 * (scan, giro 4, S-196).
 *
 * <p>{@code deleteAllFromSource} ricostruiva ogni allenamento uno per uno: due letture, una
 * cancellazione che prima legge, e l'evento che cerca la seduta chiusa da lui - cinque andate e
 * ritorno per allenamento, in una transazione sola con il lucchetto del provider tenuto, sul gesto che
 * deve essere facile quanto dare il consenso. Qui mille allenamenti di Health Connect, uno dei quali
 * visto anche da un orologio e una seduta segnata fatta da un altro: si contano le istruzioni, e si guarda
 * che il risultato sia quello di prima - gli allenamenti solo del telefono se ne vanno, quello
 * dell'orologio resta con i numeri dell'orologio, la seduta torna da fare.
 *
 * <p>Misurato sul banco il 24/09: 5.004 istruzioni e 5,7 secondi prima, 11 e 0,3 secondi dopo. La
 * soglia è 20: una regressione verso «una per allenamento» non passa per nessun numero di allenamenti.
 */
@SpringBootTest
@Import(CountedStatements.class)
@RequiresDocker
class WithdrawingConsentIsOneSweepIT extends DatabaseIntegrationTestBase {

    private static final int WORKOUTS = 1000;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ActivityService activities;

    @Test
    @DisplayName("mille allenamenti del telefono si tolgono con un numero di istruzioni che non dipende da mille")
    void oneSweep() {
        UUID athlete = ItUsers.insert(jdbc, "ritiro-consenso");
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, distance_m)
                SELECT gen_random_uuid(), ?, 'HEALTH_CONNECT', 'hc-' || n,
                       now() - make_interval(days => n), 'RUNNING', 5000
                  FROM generate_series(1, ?) n""", athlete, WORKOUTS);
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time,
                                              sport_type, distance_m, data_quality)
                SELECT gen_random_uuid(), a.user_id, a.id, 'HEALTH_CONNECT', a.external_id, a.start_time,
                       a.sport_type, a.distance_m, 50
                  FROM activities a WHERE a.user_id = ?""", athlete);
        // Lo stesso allenamento visto anche da un orologio, che ha la distanza giusta.
        UUID shared = jdbc.queryForObject(
                "SELECT id FROM activities WHERE user_id = ? AND external_id = 'hc-1'", UUID.class, athlete);
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time,
                                              sport_type, distance_m, data_quality)
                SELECT gen_random_uuid(), user_id, id, 'WATCH', 'st-1', start_time, sport_type, 5230, 80
                  FROM activities WHERE id = ?""", shared);
        // E una seduta chiusa da un allenamento solo del telefono.
        UUID closer = jdbc.queryForObject(
                "SELECT id FROM activities WHERE user_id = ? AND external_id = 'hc-2'", UUID.class, athlete);
        UUID planned = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, done_activity_id)
                VALUES (?, ?, 'RUNNING', current_date - 2, 'DONE', ?)""", planned, athlete, closer);

        CountedStatements.startOnThisThread();
        long started = System.nanoTime();
        long removed = activities.deleteAllFromSource(athlete, "HEALTH_CONNECT");
        long millis = (System.nanoTime() - started) / 1_000_000;
        int statements = CountedStatements.STATEMENTS.get();
        // Stampato apposta, come quello della home: il numero da leggere nel log della CI.
        System.out.println("S-196 withdrawal of " + WORKOUTS + " workouts: statements=" + statements
                + " ms=" + millis);

        assertThat(removed).isEqualTo(WORKOUTS);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete))
                .as("resta solo l'allenamento che l'orologio ha visto")
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT source || ':' || distance_m::int FROM activities WHERE id = ?", String.class, shared))
                .as("e parla con la voce e i numeri dell'orologio")
                .isEqualTo("WATCH:5230");
        assertThat(jdbc.queryForObject(
                "SELECT status || ':' || coalesce(done_activity_id::text, '-') FROM planned_sessions WHERE id = ?",
                String.class, planned))
                .as("la seduta che chiudeva torna da fare")
                .isEqualTo("PLANNED:-");
        assertThat(statements)
                .as("istruzioni per togliere mille allenamenti: un numero fisso, non uno per allenamento")
                .isLessThanOrEqualTo(20);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
