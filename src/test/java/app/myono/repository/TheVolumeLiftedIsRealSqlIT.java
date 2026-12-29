package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.StoryFacts;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Il tonnellaggio di una seduta, contato dal database vero.
 *
 * <p><b>Perché contro Postgres e non con dei mock.</b> Quella somma è una query <i>nativa</i>, e una
 * query nativa non la controlla nessuno: Hibernate valida il JPQL all'avvio e le native no, quindi
 * un errore di sintassi arriverebbe in produzione come un 500 su una pagina che prima funzionava.
 * Qui la si esegue.
 *
 * <p>E soprattutto c'è il caso per cui la query è scritta così: {@code reps} è un
 * {@code VARCHAR(20)} — l'atleta ci scrive «10», ma anche «8-10» o «max» — e senza il filtro sulla
 * forma del numero il {@code CAST} farebbe esplodere l'intera somma. La riga con «max» resta
 * fuori dal totale invece di portarsi via la pagina, e «8-10» conta per il più basso (S-074).
 */
@SpringBootTest
@RequiresDocker
class TheVolumeLiftedIsRealSqlIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private StoryFactsRepository story;
    @Autowired private ActivityQueryRepository feed;
    @Autowired private TrashRepository trash;

    private UUID athlete;
    private UUID session;
    private UUID exercise;

    @BeforeEach
    void anOpenSession() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "volume");
        session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Spinta', ?, now())
                """, session, athlete, java.sql.Timestamp.from(Instant.now().minusSeconds(3600)));
        exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name)
                VALUES (?, ?, 1, 'Panca piana')
                """, exercise, session);
    }

    private void set(int position, String reps, String weight, boolean completed) {
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg,
                                              completed)
                VALUES (?, ?, ?, ?, ?::numeric, ?)
                """, UUID.randomUUID(), exercise, position, reps, weight, completed);
    }

    @Test
    @DisplayName("somma ripetizioni per carico, solo sulle serie spuntate")
    void itSumsRepsTimesWeightOnTickedSetsOnly() {
        set(1, "10", "84", true);      // 840
        set(2, "8", "84.5", true);     // 676
        set(3, "10", "84", false);     // non spuntata: fuori
        set(4, "10", null, true);      // a corpo libero: nessun carico, fuori

        assertThat(sessions.volumeLifted(session, athlete))
                .isEqualByComparingTo(new BigDecimal("1516.0"));
    }

    @Test
    @DisplayName("una ripetizione scritta a parole non fa esplodere la somma")
    void repsThatAreNotANumberAreLeftOut() {
        set(1, "10", "60", true);      // 600
        set(2, "8-10", "60", true);    // la forbice conta per il più basso: 480 (S-074)
        set(3, "max", "60", true);     // non è un numero: fuori, e non solleva un errore
        // Un numero con qualcosa attaccato: fuori, come nella stima delle calorie. È il caso che
        // decide il filtro sulla forma - per «max» basta già substring, che dà null (giro 3).
        set(4, "10x", "60", true);

        assertThat(sessions.volumeLifted(session, athlete))
                .isEqualByComparingTo(new BigDecimal("1080.0"));
    }

    /**
     * La stessa somma, nella query della cartolina.
     *
     * <p>Sono due SQL diversi — uno conta per la carta della home, l'altro per la maschera da
     * condividere — e tutte e due parsificano {@code reps} con lo stesso filtro. Provarne uno sola
     * lascerebbe l'altro senza nessuno che lo esegue prima della produzione, che è esattamente il
     * modo in cui una query nativa sbagliata arriva in fondo.
     */
    @Test
    @DisplayName("e la cartolina legge lo stesso volume")
    void theShareCardReadsTheSameVolume() {
        set(1, "10", "84", true);      // 840
        set(2, "8-10", "84", true);    // 672: il più basso della forbice
        set(3, "10x", "84", true);     // fuori dal carico, come nell'altra query; ma è una serie fatta
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, calories)
                VALUES (?, ?, 'IN_APP', ?, now(), 'STRENGTH', 3600, 412)
                """, UUID.randomUUID(), athlete, session.toString());

        StoryFacts facts = story.find(session, athlete).orElseThrow();

        assertThat(facts.gym()).isTrue();
        assertThat(facts.volumeKg()).isEqualTo(840 + 672);
        assertThat(facts.setsDone()).isEqualTo(3);
        assertThat(facts.exercisesDone()).as("la carta Racing conta gli esercizi con almeno una serie fatta").isEqualTo(1);
    }

    @Test
    @DisplayName("un esercizio senza nessuna serie fatta non conta fra gli esercizi della cartolina")
    void anExerciseWithNothingDoneIsNotCounted() {
        set(1, "10", "84", true);
        UUID skipped = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name)
                VALUES (?, ?, 2, 'Croci ai cavi')
                """, skipped, session);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '12', 15, false)
                """, UUID.randomUUID(), skipped);
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, calories)
                VALUES (?, ?, 'IN_APP', ?, now(), 'STRENGTH', 3600, 412)
                """, UUID.randomUUID(), athlete, session.toString());

        assertThat(story.find(session, athlete).orElseThrow().exercisesDone()).isEqualTo(1);
    }

    /** 29/12, Davide: «verifica che il peso venga calcolato per due negli esercizi ad arto singolo». The map did, these did not. */
    @Test
    @DisplayName("a braccio o gamba singola i chili contano due volte: in elenco, sulla cartolina, nel feed e nel Cestino")
    void oneSideAtATimeCountsTwice() {
        set(1, "10", "20", true);      // 200 per lato
        jdbc.update("UPDATE workout_exercise_notes SET single_limb = true WHERE id = ?", exercise);
        UUID both = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 2, 'Squat')",
                both, session);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '5', 100, true)
                """, UUID.randomUUID(), both);
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, calories)
                VALUES (?, ?, 'IN_APP', ?, now(), 'STRENGTH', 3600, 412)
                """, UUID.randomUUID(), athlete, session.toString());

        assertThat(sessions.volumeLifted(session, athlete)).isEqualByComparingTo("900");
        assertThat(new BigDecimal(sessions.volumesLifted(java.util.List.of(session), athlete).get(0)[1].toString()))
                .isEqualByComparingTo("900");
        assertThat(story.find(session, athlete).orElseThrow().volumeKg()).isEqualTo(900);
        assertThat(feed.liftedIn(java.util.List.of(session), java.util.List.of(athlete)).get(session)).isEqualByComparingTo("900");
        assertThat(trash.workoutFacts(athlete, null, session).tonnageKg()).isEqualByComparingTo("900");
    }

    /** «Attività recenti» reads fifteen sessions in one query: the same sum, by session, only the athlete's. */
    @Test
    @DisplayName("le quindici sedute di «Attività recenti» si sommano in una query, una riga per seduta")
    void manySessionsAreSummedInOneQuery() {
        set(1, "10", "84", true);      // 840
        set(2, "8-10", "84", true);    // 672
        set(3, "max", "84", true);     // fuori

        java.util.List<Object[]> rows = sessions.volumesLifted(
                java.util.List.of(session, UUID.randomUUID()), athlete);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)[0]).isEqualTo(session);
        assertThat(new BigDecimal(rows.get(0)[1].toString())).isEqualByComparingTo(new BigDecimal("1512"));

        assertThat(sessions.volumesLifted(java.util.List.of(session), UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("la seduta di un altro atleta vale zero, non la sua somma")
    void anotherAthletesSessionIsNotReadable() {
        set(1, "10", "84", true);

        assertThat(sessions.volumeLifted(session, UUID.randomUUID()))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }
}
