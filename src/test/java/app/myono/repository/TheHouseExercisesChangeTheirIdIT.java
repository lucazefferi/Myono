package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * <b>V225 sposta le righe degli atleti dagli id {@code hybrx_…} del catalogo a {@code own_…}</b> (Luca, 12/11:
 * <i>«Rinomina con un nome che non contiene myono»</i>, <i>«ovviamente mantieni il nome esercizio»</i>). Su PostgreSQL:
 * la migrazione è già girata su un database vuoto, dove non aveva niente da spostare, quindi la prova rimette le righe
 * com'erano in produzione e riesegue le sue istruzioni, lette dal file - quelle che girano in produzione, non una copia.
 *
 * <p>Due cose che in produzione ci sono e in un database di prova no: una riga del catalogo con l'id di prima che non
 * ha ancora la sua gemella (la migrazione gira prima del caricamento del file), e le righe di una scheda e di una
 * seduta che la citano.
 */
@SpringBootTest
@RequiresDocker
class TheHouseExercisesChangeTheirIdIT extends DatabaseIntegrationTestBase {

    private static final String BEFORE = "hybrx_it_house_move";
    private static final String AFTER = "own_it_house_move";

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("la scheda e la seduta passano all'id nuovo, con lo stesso nome; l'id di prima resta, ritirato; il resto non si tocca")
    void theRowsMoveAndTheOldIdStaysRetired() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "house-ids");
        UUID card = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", card, athlete);
        try {
            jdbc.update("INSERT INTO exercise_catalog (id, name_it, name_en) VALUES (?, 'Prova di casa', 'House test')",
                    BEFORE);
            UUID ours = exercise(card, 1, "Prova di casa", BEFORE);
            UUID published = exercise(card, 2, "Thruster", "hybrx_thruster");
            UUID theirs = exercise(card, 3, "Squat con bilanciere", "Barbell_Squat");
            UUID free = exercise(card, 4, "Squat mio", null);
            UUID done = session(athlete, ours, BEFORE);

            jdbc.execute(theMigration());

            assertThat(catalogOf(ours)).isEqualTo(AFTER);
            assertThat(catalogOf(published)).as("un id del file, che la gemella l'ha già").isEqualTo("own_thruster");
            assertThat(catalogOf(theirs)).as("un id della sorgente non si tocca").isEqualTo("Barbell_Squat");
            assertThat(catalogOf(free)).isNull();
            assertThat(jdbc.queryForObject("SELECT catalog_id FROM workout_exercise_notes WHERE id = ?", String.class,
                    done)).as("la seduta fatta segue la scheda: lo storico dell'esercizio resta uno").isEqualTo(AFTER);
            assertThat(jdbc.queryForMap("SELECT name_it, name_en, retired FROM exercise_catalog WHERE id = ?", AFTER))
                    .as("la riga nuova nasce dalla migrazione, con i nomi di prima")
                    .isEqualTo(Map.of("name_it", "Prova di casa", "name_en", "House test", "retired", false));
            assertThat(jdbc.queryForObject("SELECT retired FROM exercise_catalog WHERE id = ?", Boolean.class, BEFORE))
                    .as("un id pubblicato non sparisce: resta, ritirato").isTrue();

            jdbc.execute(theMigration());
            assertThat(catalogOf(ours)).as("rieseguita non cambia niente").isEqualTo(AFTER);
        } finally {
            jdbc.update("DELETE FROM workout_sessions WHERE user_id = ?", athlete);
            jdbc.update("DELETE FROM training_plans WHERE id = ?", card);
            jdbc.update("DELETE FROM exercise_catalog WHERE id IN (?, ?)", BEFORE, AFTER);
        }
    }

    private static String theMigration() throws Exception {
        String sql = new ClassPathResource("db/migration/V225__the_house_exercises_change_their_id.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        // Fuori da una migrazione SET LOCAL avvisa e basta: contano le istruzioni, dalla prima.
        return sql.substring(sql.indexOf("INSERT INTO exercise_catalog"));
    }

    private UUID exercise(UUID card, int position, String name, String catalogId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, card, position, name, catalogId, catalogId == null ? null : "CHOICE");
        return id;
    }

    private UUID session(UUID athlete, UUID line, String catalogId) {
        UUID session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Spinta', now() - interval '2 hours', now() - interval '1 hour')
                """, session, athlete);
        UUID note = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, plan_exercise_id, catalog_id)
                VALUES (?, ?, 1, 'Prova di casa', ?, ?)
                """, note, session, line, catalogId);
        return note;
    }

    private String catalogOf(UUID exercise) {
        return jdbc.queryForObject("SELECT catalog_id FROM training_plan_exercises WHERE id = ?", String.class,
                exercise);
    }
}
