package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.service.TrainingPlanService;

/**
 * I nomi suoi per il menu a tendina (09/10, Luca: <i>«se scrivo Pip anche se nel catalogo standard non c'è nessun
 * esercizio deve comparire il nome pescato dal catalogo custom dello user»</i>): gli esercizi delle sue schede senza il
 * catalogo, una volta sola, i piu' recenti prima - e niente di un altro atleta, niente del catalogo, niente segnaposto.
 */
@SpringBootTest
@RequiresDocker
class AnAthletesOwnNamesComeBackIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanExerciseRepository exercises;

    @Test
    @DisplayName("i nomi fuori dal catalogo delle sue schede: suoi, una volta, i piu' recenti prima")
    void ownNamesAreHisAndOnce() {
        UUID athlete = ItUsers.insert(jdbc, "own-" + UUID.randomUUID());
        UUID other = ItUsers.insert(jdbc, "other-" + UUID.randomUUID());
        UUID old = card(athlete, "2026-09-01T10:00:00Z");
        UUID recent = card(athlete, "2026-10-08T10:00:00Z");
        UUID theirs = card(other, "2026-10-09T10:00:00Z");
        exercise(old, 1, "Pippo", null);
        exercise(old, 2, "Stacco mio", null);
        exercise(recent, 1, "Pippo", null);
        exercise(recent, 2, "Panca piana con bilanciere", BENCH);
        exercise(recent, 3, TrainingPlanService.NEW_EXERCISE_NAME, null);
        exercise(theirs, 1, "Segreto dell'altro", null);

        assertThat(exercises.ownNames(athlete, TrainingPlanService.NEW_EXERCISE_NAME, PageRequest.of(0, 50)))
                .containsExactly("Pippo", "Stacco mio");
    }

    private UUID card(UUID athlete, String updatedAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Scheda')", id, athlete);
        jdbc.update("UPDATE training_plans SET updated_at = CAST(? AS timestamptz) WHERE id = ?", updatedAt, id);
        return id;
    }

    private void exercise(UUID card, int position, String name, String catalogId) {
        jdbc.update("""
                INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), card, position, name, catalogId, catalogId == null ? null : "CHOICE");
    }
}
