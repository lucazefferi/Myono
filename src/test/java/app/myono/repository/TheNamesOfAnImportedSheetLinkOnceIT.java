package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * <b>V276 collega una volta le schede e le sedute già salvate con i nomi della scheda «Ipertrofia»</b> (07/12, Luca:
 * <i>«Perché così tanti esercizi non hanno immagine?»</i>, e scelto «Ricollega una volta»). Su PostgreSQL: la migrazione
 * è già girata su un database vuoto, quindi la prova mette le righe di prima e riesegue le sue istruzioni, lette dal file.
 *
 * <p>Il nome resta com'è scritto; si collega solo un nome libero (nessun id, nessun «da chi»), con qualunque maiuscola e
 * punteggiatura, come li legge il catalogo; un nome già collegato, uno che i sette non nominano e la French press al
 * cavo alto restano come sono.
 */
@SpringBootTest
@RequiresDocker
class TheNamesOfAnImportedSheetLinkOnceIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("le schede e le sedute con i sette nomi si collegano, con il nome di prima; il resto resta")
    void theFreeNamesLinkOnce() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "ipertrofia");
        UUID card = card(athlete);
        UUID incline = exercise(card, 1, "Distensioni - panca inclinata", null, null);
        UUID legs = exercise(card, 2, "FLESSIONI DELLE GAMBE", null, null);
        UUID french = exercise(card, 3, "French press con un braccio - cavo alto", null, null);
        UUID chosen = exercise(card, 4, "Pec fly", "Cable_Crossover", "CHOICE");
        UUID own = exercise(card, 5, "Panca personal", null, null);
        UUID session = session(athlete);
        UUID hammer = note(session, 1, "Flessioni delle braccia - presa a martello", null, null);
        UUID swap = note(session, 2, "Pec fly", null, "Croci con manubri");
        UUID linked = note(session, 3, "Flessioni del busto", "Cable_Crunch", null);
        UUID free = note(session, 4, "Panca personal", null, null);

        for (String statement : theMigration()) {
            jdbc.execute(statement);
        }

        assertThat(exercise(incline)).containsEntry("catalog_id", "Barbell_Incline_Bench_Press_-_Medium_Grip")
                .containsEntry("catalog_linked_by", "ALIAS")
                .as("il nome com'è scritto").containsEntry("name", "Distensioni - panca inclinata");
        assertThat(exercise(legs)).as("con qualunque maiuscola").containsEntry("catalog_id", "Lying_Leg_Curls");
        assertThat(exercise(french)).as("il catalogo non ce l'ha").containsEntry("catalog_id", null);
        assertThat(exercise(chosen)).as("già collegato: resta").containsEntry("catalog_id", "Cable_Crossover")
                .containsEntry("catalog_linked_by", "CHOICE");
        assertThat(exercise(own)).containsEntry("catalog_id", null).containsEntry("catalog_linked_by", null);
        assertThat(note(hammer)).isEqualTo("Hammer_Curls");
        assertThat(note(swap)).as("una sostituzione è l'esercizio che ha preso il posto (V148)").isEqualTo("Butterfly");
        assertThat(note(linked)).as("già collegata: resta").isEqualTo("Cable_Crunch");
        assertThat(note(free)).isNull();
    }

    private static String[] theMigration() throws Exception {
        String sql = new ClassPathResource("db/migration/V276__the_names_of_an_imported_sheet_link_once.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        // Fuori da una migrazione SET LOCAL avvisa e basta: contano le due istruzioni, dalla prima WITH.
        return sql.substring(sql.indexOf("WITH ")).split(";\\s*(?=WITH )");
    }

    private UUID card(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Ipertrofia')", id, athlete);
        return id;
    }

    private UUID exercise(UUID card, int position, String name, String catalogId, String linkedBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, card, position, name, catalogId, linkedBy);
        return id;
    }

    private UUID session(UUID athlete) {
        UUID session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Ipertrofia', now() - interval '2 hours', now() - interval '1 hour')
                """, session, athlete);
        return session;
    }

    private UUID note(UUID session, int position, String name, String catalogId, String replacedFrom) {
        UUID note = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id, replaced_from)
                VALUES (?, ?, ?, ?, ?, ?)
                """, note, session, position, name, catalogId, replacedFrom);
        return note;
    }

    private Map<String, Object> exercise(UUID id) {
        return jdbc.queryForMap(
                "SELECT name, catalog_id, catalog_linked_by FROM training_plan_exercises WHERE id = ?", id);
    }

    private String note(UUID id) {
        return jdbc.queryForObject("SELECT catalog_id FROM workout_exercise_notes WHERE id = ?", String.class, id);
    }
}
