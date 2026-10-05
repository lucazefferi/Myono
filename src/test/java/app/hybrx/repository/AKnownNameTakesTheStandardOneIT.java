package app.hybrx.repository;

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

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * <b>V140 porta al nome standard i nomi già salvati che il catalogo riconosce</b> (05/10, Luca: <i>«se metto panca
 * piana ma abbiamo Panca Piana deve diventare nome standard»</i>, una volta sola per quelli di prima). Su PostgreSQL:
 * la migrazione è già girata su un database vuoto, quindi la prova rimette le righe di prima e riesegue la sua
 * istruzione, letta dal file - quella che girerà in produzione, non una copia.
 *
 * <p>Solo i sinonimi (ALIAS), nella lingua salvata dell'atleta; la scelta dalla lista, il collegamento dell'atleta e il
 * nome libero restano; la lettura dei muscoli fatta per il nome di prima resta.
 */
@SpringBootTest
@RequiresDocker
class AKnownNameTakesTheStandardOneIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("il sinonimo prende il nome standard nella lingua dell'atleta; scelta, atleta e libero restano")
    void theSynonymTakesTheStandardName() throws Exception {
        UUID italian = ItUsers.insert(jdbc, "standard-it");
        jdbc.update("UPDATE users SET preferred_language = 'it' WHERE id = ?", italian);
        UUID english = ItUsers.insert(jdbc, "standard-en");
        jdbc.update("UPDATE users SET preferred_language = 'en' WHERE id = ?", english);
        UUID card = card(italian);
        UUID theirs = card(english);

        UUID alias = exercise(card, 1, "panca piana", BENCH, "ALIAS", "panca piana");
        UUID chosen = exercise(card, 2, "Barbell bench press", BENCH, "CHOICE", null);
        UUID mine = exercise(card, 3, "Panca personal", BENCH, "ATHLETE", null);
        UUID free = exercise(card, 4, "Squat mio", null, null, null);
        UUID otherReading = exercise(card, 5, "bench press", BENCH, "ALIAS", "Squat");
        UUID inEnglish = exercise(theirs, 1, "panca piana", BENCH, "ALIAS", null);

        jdbc.execute(theMigration());

        assertThat(row(alias)).containsEntry("name", "Panca piana con bilanciere")
                .as("letto per il nome di prima: lo stesso esercizio").containsEntry("read_name",
                        "Panca piana con bilanciere");
        assertThat(row(chosen)).as("scelto dalla lista: resta").containsEntry("name", "Barbell bench press");
        assertThat(row(mine)).as("collegato dall'atleta: il nome è suo").containsEntry("name", "Panca personal");
        assertThat(row(free)).as("un nome libero, un esercizio a sé").containsEntry("name", "Squat mio");
        assertThat(row(otherReading)).containsEntry("name", "Panca piana con bilanciere")
                .as("una lettura di un altro nome resta da rifare").containsEntry("read_name", "Squat");
        assertThat(row(inEnglish)).as("nella lingua dell'atleta").containsEntry("name", "Barbell bench press");
    }

    private static String theMigration() throws Exception {
        String sql = new ClassPathResource("db/migration/V140__a_known_name_takes_the_standard_one.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        // Fuori da una migrazione SET LOCAL avvisa e basta: l'istruzione che conta è l'UPDATE.
        return sql.substring(sql.indexOf("UPDATE training_plan_exercises"));
    }

    private UUID card(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", id, athlete);
        return id;
    }

    private UUID exercise(UUID card, int position, String name, String catalogId, String linkedBy,
            String readName) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by,
                                                     read_name, muscle_load)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, card, position, name, catalogId, linkedBy, readName, readName == null ? null : "UPPER");
        return id;
    }

    private Map<String, Object> row(UUID exercise) {
        return jdbc.queryForMap("SELECT name, read_name FROM training_plan_exercises WHERE id = ?", exercise);
    }
}
