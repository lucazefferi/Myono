package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * {@link TestLoadAnswerRepository} su PostgreSQL (03/11, V197): la risposta ai carichi del test di forza per una scheda si
 * scrive una volta sola, un secondo tocco non scrive niente e non va in errore, e la risposta è dell'atleta.
 */
@SpringBootTest
@RequiresDocker
class AStrengthTestAnswerIsKeptIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TestLoadAnswerRepository answers;

    @Test
    @DisplayName("una volta sola per test e scheda, e solo per l'atleta")
    void onceAndOnlyTheirs() {
        UUID athlete = ItUsers.insert(jdbc, "carichi-del-test");
        UUID other = ItUsers.insert(jdbc, "carichi-di-un-altro");
        UUID event = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'TEST', 'Test di forza')",
                event, athlete, LocalDate.now());
        UUID result = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, sport, bench_kg, bench_reps)"
                + " VALUES (?, ?, ?, ?, 'STRENGTH', 75, 5)", result, athlete, event, LocalDate.now());
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", plan, athlete);

        assertThat(answers.answered(athlete, result, plan)).isFalse();
        answers.answer(athlete, result, plan, true);
        answers.answer(athlete, result, plan, false);

        assertThat(answers.answered(athlete, result, plan)).isTrue();
        assertThat(answers.answered(other, result, plan)).as("non è sua").isFalse();
        assertThat(jdbc.queryForObject("SELECT applied FROM test_load_answers WHERE result_id = ?", Boolean.class, result))
                .as("la prima risposta resta").isTrue();
    }
}
