package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HistoryRow;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.StoryFactsRepository;
import app.myono.repository.TrainingHistoryRepository;

/**
 * Una seduta di palestra fusa nell'allenamento che l'orologio aveva già mandato resta una seduta.
 *
 * <p>Giro 3 dello scan (C-1). È l'ordine naturale in palestra: si ferma l'orologio, si apre Myono per
 * premere «Termina», e all'apertura la pagina sincronizza Health Connect - l'allenamento
 * dell'orologio arriva per primo, e «Termina» ci fonde dentro la seduta. La riga che sopravvive è
 * quella dell'orologio, e l'id della seduta sta solo nella sua osservazione {@code IN_APP}. I quattro
 * punti che riconoscevano la seduta guardavano la riga: lo storico la mostrava due volte, la
 * cartolina non la trovava, la home diceva «tonnellaggio non registrato», e cancellarla dalla home
 * lasciava la seduta nello storico. Qui le righe sono scritte come le scrive la fusione.
 */
@SpringBootTest
@RequiresDocker
class AWorkoutTheWatchSawFirstIsOneWorkoutIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingHistoryRepository history;
    @Autowired private StoryFactsRepository stories;
    @Autowired private ActivityQueryRepository activities;
    @Autowired private ActivityService activityService;

    private UUID athlete;
    private UUID session;
    private UUID watchRow;

    @BeforeEach
    void theWatchFirstThenTheSession() {
        athlete = ItUsers.insert(jdbc, "watch-first");
        Instant started = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Petto e tricipiti', ?, ?)
                """, session, athlete, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name)
                VALUES (?, ?, 1, 'Panca piana')
                """, exercise, session);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '8', 60::numeric, true)
                """, UUID.randomUUID(), exercise);

        watchRow = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, title)
                VALUES (?, ?, 'HEALTH_CONNECT', 'hc-1', ?, 'STRENGTH', 3600, 'Allenamento di forza')
                """, watchRow, athlete, Timestamp.from(started));
        for (String[] observation : new String[][] {{"HEALTH_CONNECT", "hc-1", "60"},
                {"IN_APP", session.toString(), "50"}}) {
            jdbc.update("""
                    INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id,
                                                  start_time, sport_type, duration_s, data_quality)
                    VALUES (?, ?, ?, ?, ?, ?, 'STRENGTH', 3600, ?)
                    """, UUID.randomUUID(), athlete, watchRow, observation[0], observation[1],
                    Timestamp.from(started), Integer.parseInt(observation[2]));
        }
    }

    @Test
    @DisplayName("lo storico la mostra una volta, come seduta di palestra")
    void theHistoryShowsItOnce() {
        assertThat(history.findPage(athlete, 20, 0))
                .singleElement()
                .satisfies(row -> assertThat(row.kind()).isEqualTo(HistoryRow.Kind.GYM));
    }

    @Test
    @DisplayName("la cartolina la trova dalla riga dello storico e dalla home, con le serie")
    void theStoryFindsIt() {
        assertThat(stories.find(session, athlete)).as("dall'id della seduta, come lo storico")
                .hasValueSatisfying(facts -> assertThat(facts.gym()).isTrue());
        assertThat(stories.find(watchRow, athlete)).as("dall'id dell'attività, come la home")
                .hasValueSatisfying(facts -> assertThat(facts.setsDone()).isEqualTo(1));
    }

    @Test
    @DisplayName("la home sa quale seduta c'è dietro, e ne legge il tonnellaggio")
    void theHomeKnowsTheSession() {
        assertThat(activities.since(athlete, Instant.now().minus(1, ChronoUnit.DAYS), 10))
                .singleElement()
                .satisfies(row -> assertThat(row.inAppSessionId()).isEqualTo(session));
    }

    @Test
    @DisplayName("cancellarla dalla home toglie anche la seduta")
    void deletingFromTheHomeTakesTheSession() {
        activityService.delete(watchRow, athlete);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_sessions WHERE id = ?",
                Integer.class, session)).isZero();
    }

    /**
     * E un id di un provider non è una seduta, nemmeno quando ne ha la forma.
     *
     * <p>Spostata dalla prova del servizio, dove la regola stava in Java: {@code external_id} porta
     * anche gli id dei provider, e un provider che identificasse i suoi allenamenti con degli UUID
     * manderebbe a cancellare una seduta che non è la sua. Il guardiano è l'osservazione
     * {@code IN_APP}, non la forma dell'id.
     */
    @Test
    @DisplayName("un allenamento di una fonte esterna con l'id di una seduta non si porta via la seduta")
    void aProviderIdThatLooksLikeASessionIsNotOne() {
        UUID providerRow = UUID.randomUUID();
        Instant started = Instant.now().minus(1, ChronoUnit.DAYS);
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type)
                VALUES (?, ?, 'WATCH', ?, ?, 'RUNNING')
                """, providerRow, athlete, session.toString(), Timestamp.from(started));
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id,
                                              start_time, sport_type, data_quality)
                VALUES (?, ?, ?, 'WATCH', ?, ?, 'RUNNING', 50)
                """, UUID.randomUUID(), athlete, providerRow, session.toString(), Timestamp.from(started));

        activityService.delete(providerRow, athlete);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_sessions WHERE id = ?",
                Integer.class, session)).isEqualTo(1);
    }
}
