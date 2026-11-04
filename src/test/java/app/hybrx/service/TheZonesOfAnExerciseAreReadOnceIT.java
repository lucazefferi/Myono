package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.model.BodyArea;
import app.hybrx.model.ExerciseLoad;
import app.hybrx.repository.TrainingPlanExerciseRepository;

/**
 * <b>Le zone di un nome libero si leggono una volta</b> (V200, 04/11). Luca, 03/11, su «Forza, giovedì 05/11: non so cosa
 * carica»: <i>«Dovrebbe leggere la scheda e capire cosa tocca, analizza»</i>. Un esercizio letto prima di V200 ha il
 * carico e non le zone, e la query di chi è da leggere lo deve trovare; letto con le zone - anche vuote, quando il modello
 * non le ha sapute dire - non più. Un esercizio collegato al catalogo le zone non le chiede. E il {@code CHECK} tiene
 * fuori quello che non è una zona. Su PostgreSQL, perché la condizione è nella query.
 */
@SpringBootTest
@RequiresDocker
class TheZonesOfAnExerciseAreReadOnceIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanExerciseRepository exercises;
    @Autowired private ExerciseReadingStore store;

    private UUID exercise(UUID plan, int position, String name, String catalogId, String load, String zones) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by,
                    muscle_load, read_name, loaded_zones)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, plan, position, name, catalogId, catalogId == null ? null : "CHOICE", load,
                load == null ? null : name, zones);
        return id;
    }

    private List<UUID> toRead(UUID athlete) {
        return exercises.toRead(athlete, TrainingPlanService.NEW_EXERCISE_NAME,
                org.springframework.data.domain.PageRequest.of(0, 40)).stream()
                .map(app.hybrx.model.TrainingPlanExercise::getId).toList();
    }

    @Test
    @DisplayName("letto prima delle zone si rilegge una volta; con le zone, o collegato al catalogo, no")
    void theZonesAreAskedOnce() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "zones-once");
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, ?)", plan, athlete, "Metabolico");
        UUID before = exercise(plan, 1, "Rematore con elastico", null, "UPPER", null);
        UUID unread = exercise(plan, 2, "Giro della morte", null, null, null);
        UUID withZones = exercise(plan, 3, "Curl strano", null, "UPPER", "BICEPS,ELBOW");
        UUID notKnown = exercise(plan, 4, "Mistero", null, "OTHER", "");
        UUID linked = exercise(plan, 5, "Panca piana con bilanciere", "Barbell_Bench_Press_-_Medium_Grip", "UPPER",
                null);

        assertThat(toRead(athlete)).containsExactlyInAnyOrder(before, unread)
                .doesNotContain(withZones, notKnown, linked);

        assertThat(store.write(athlete, List.of(new ExerciseReadingStore.Written(before, "Rematore con elastico",
                new ExerciseTable.Reading(ExerciseLoad.UPPER, null), EnumSet.of(BodyArea.UPPER_BACK, BodyArea.BICEPS)))))
                .isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT loaded_zones FROM training_plan_exercises WHERE id = ?", String.class,
                before)).isEqualTo("UPPER_BACK,BICEPS");
        assertThat(toRead(athlete)).containsExactly(unread);
        assertThat(exercises.findOwned(athlete, List.of(withZones)).get(0).getLoadedZones())
                .contains(EnumSet.of(BodyArea.BICEPS, BodyArea.ELBOW));
    }

    @Test
    @DisplayName("il database rifiuta una zona che non è nell'elenco")
    void onlyAZoneIsWritten() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "zones-check");
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, ?)", plan, athlete, "Petto");

        assertThatThrownBy(() -> exercise(plan, 1, "Curl", null, "UPPER", "BICEPS,TOES"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> exercise(plan, 2, "Curl", null, "UPPER", "BICEPS,"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
