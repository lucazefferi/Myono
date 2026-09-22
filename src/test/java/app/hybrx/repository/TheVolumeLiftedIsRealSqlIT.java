package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.StoryFacts;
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
 * forma del numero il {@code CAST} farebbe esplodere l'intera somma. La riga con «8-10» resta
 * fuori dal totale invece di portarsi via la pagina.
 */
@SpringBootTest
@RequiresDocker
class TheVolumeLiftedIsRealSqlIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private StoryFactsRepository story;

    private UUID athlete;
    private UUID session;
    private UUID exercise;

    @BeforeEach
    void anOpenSession() {
        jdbc.update("DELETE FROM users");
        athlete = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, display_name, created_at)
                VALUES (?, ?, 'x', 'Atleta', now())
                """, athlete, "volume-" + athlete + "@example.com");
        session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Spinta', ?, now())
                """, session, athlete, Instant.now().minusSeconds(3600));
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
        set(2, "8-10", "60", true);    // non è un numero: fuori, e non solleva un errore
        set(3, "max", "60", true);     // idem

        assertThat(sessions.volumeLifted(session, athlete))
                .isEqualByComparingTo(new BigDecimal("600.0"));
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
    @DisplayName("e la cartolina legge lo stesso tonnellaggio")
    void theShareCardReadsTheSameVolume() {
        set(1, "10", "84", true);      // 840
        set(2, "8-10", "84", true);    // fuori
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, calories)
                VALUES (?, ?, 'IN_APP', ?, now(), 'STRENGTH', 3600, 412)
                """, UUID.randomUUID(), athlete, session.toString());

        StoryFacts facts = story.find(session, athlete).orElseThrow();

        assertThat(facts.gym()).isTrue();
        assertThat(facts.volumeKg()).isEqualTo(840);
        assertThat(facts.setsDone()).isEqualTo(2);
    }

    @Test
    @DisplayName("la seduta di un altro atleta vale zero, non la sua somma")
    void anotherAthletesSessionIsNotReadable() {
        set(1, "10", "84", true);

        assertThat(sessions.volumeLifted(session, UUID.randomUUID()))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }
}
