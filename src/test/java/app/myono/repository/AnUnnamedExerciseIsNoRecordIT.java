package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.GymRecord;

/**
 * Un esercizio aggiunto e mai rinominato non è un record (giro 3, M-5).
 *
 * <p>Tutti gli esercizi aggiunti in palestra nascono «Nuovo esercizio», e i massimali raggruppano per
 * nome: un curl da 12 kg e uno squat da 100 diventavano un record solo, «Nuovo esercizio 100 kg».
 */
@SpringBootTest
@RequiresDocker
class AnUnnamedExerciseIsNoRecordIT extends DatabaseIntegrationTestBase {

    private static final String PLACEHOLDER = "Nuovo esercizio";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private GymRecordRepository lifts;

    private void lift(UUID athlete, String name, int kilos) {
        UUID session = UUID.randomUUID();
        Instant when = Instant.now().minus(2, ChronoUnit.DAYS);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Palestra', ?, ?)
                """, session, athlete, Timestamp.from(when), Timestamp.from(when.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name)
                VALUES (?, ?, 1, ?)
                """, exercise, session, name);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '8', ?, true)
                """, UUID.randomUUID(), exercise, kilos);
    }

    @Test
    @DisplayName("due esercizi mai rinominati non fanno un record; lo squat con il suo nome sì")
    void thePlaceholderIsNotAnExercise() {
        UUID athlete = ItUsers.insert(jdbc, "unnamed-lift");
        lift(athlete, PLACEHOLDER, 12);
        lift(athlete, PLACEHOLDER, 100);
        lift(athlete, "Squat", 90);

        assertThat(lifts.bestLifts(athlete, ZoneId.of("Europe/Rome"), PLACEHOLDER))
                .extracting(GymRecord::exercise)
                .containsExactly("Squat");
    }
}
