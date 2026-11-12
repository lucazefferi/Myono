package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.service.TrainingPlanService;

/**
 * I nomi suoi per il menu a tendina (09/10, Luca: <i>«se scrivo Pip anche se nel catalogo standard non c'è nessun
 * esercizio deve comparire il nome pescato dal catalogo custom dello user»</i>): gli esercizi delle sue schede senza il
 * catalogo, una volta sola, i piu' recenti prima - e niente di un altro atleta, niente del catalogo, niente segnaposto.
 * E dai suoi allenamenti, anche un esercizio mai tenuto in una scheda (Luca: «Si», alla domanda se proporre anche quelli).
 */
@SpringBootTest
@RequiresDocker
class AnAthletesOwnNamesComeBackIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanExerciseRepository exercises;

    @Test
    @DisplayName("i nomi fuori dal catalogo delle sue schede e dei suoi allenamenti: suoi, una volta, i piu' recenti prima")
    void ownNamesAreHisAndOnce() {
        UUID athlete = ItUsers.insert(jdbc, "own-" + UUID.randomUUID());
        UUID other = ItUsers.insert(jdbc, "other-" + UUID.randomUUID());
        UUID old = card(athlete);
        UUID recent = card(athlete);
        UUID theirs = card(other);
        exercise(old, 1, "Pippo", null);
        exercise(old, 2, "Stacco mio", null);
        exercise(recent, 1, "Pippo", null);
        exercise(recent, 2, "Panca piana con bilanciere", BENCH);
        exercise(recent, 3, TrainingPlanService.NEW_EXERCISE_NAME, null);
        exercise(theirs, 1, "Segreto dell'altro", null);
        // Le schede hanno la data di adesso (la mette il database, a ogni scrittura); gli allenamenti sono di anni fa.
        UUID workout = workout(athlete, "2020-10-05T18:00:00Z");
        logged(workout, 1, "Affondo mio", null);
        logged(workout, 2, "Pippo", null);
        logged(workout, 3, "Panca piana con bilanciere", BENCH);
        logged(workout(athlete, "2020-09-01T18:00:00Z"), 1, "Remata vecchia", null);
        logged(workout(other, "2020-10-09T18:00:00Z"), 1, "Segreto in seduta", null);

        assertThat(exercises.ownNames(athlete, TrainingPlanService.NEW_EXERCISE_NAME, 50))
                .containsExactly("Pippo", "Stacco mio", "Affondo mio", "Remata vecchia");
        assertThat(exercises.ownNames(athlete, TrainingPlanService.NEW_EXERCISE_NAME, 3))
                .as("il tetto tiene i piu' recenti").containsExactly("Pippo", "Stacco mio", "Affondo mio");
    }

    private UUID card(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Scheda')", id, athlete);
        return id;
    }

    private void exercise(UUID card, int position, String name, String catalogId) {
        jdbc.update("""
                INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), card, position, name, catalogId, catalogId == null ? null : "CHOICE");
    }

    private UUID workout(UUID athlete, String startedAt) {
        UUID id = UUID.randomUUID();
        Instant at = Instant.parse(startedAt);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Gambe', ?, ?)
                """, id, athlete, Timestamp.from(at), Timestamp.from(at.plusSeconds(3600)));
        return id;
    }

    private void logged(UUID workout, int position, String name, String catalogId) {
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), workout, position, name, catalogId);
    }
}
