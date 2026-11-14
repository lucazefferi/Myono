package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * <b>V228 toglie dal catalogo i 35 id di prima degli esercizi di casa</b> (Luca, 14/11: <i>«Sì, cancellali»</i>), dopo
 * aver spostato sul gemello {@code own_…} quello che li citasse ancora. Su PostgreSQL: la migrazione è già girata su un
 * database vuoto, quindi la prova rimette le righe com'erano in produzione e riesegue le sue istruzioni, lette dal file.
 * Il prefisso di prima la prova lo legge dalla migrazione, che è l'unico posto dove resta scritto.
 */
@SpringBootTest
@RequiresDocker
class TheRetiredHouseIdsLeaveIT extends DatabaseIntegrationTestBase {

    private static final String AFTER = "own_it_house_leave";

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("la scheda e la seduta passano al gemello, l'id di prima se ne va, il resto non si tocca")
    void theRowsMoveAndTheOldIdLeaves() throws Exception {
        String sql = theMigration();
        String before = prefixOf(sql) + "it_house_leave";
        UUID athlete = ItUsers.insert(jdbc, "house-leave");
        UUID card = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", card, athlete);
        try {
            jdbc.update("INSERT INTO exercise_catalog (id, name_it, name_en, retired) VALUES (?, 'Prova', 'Test', TRUE)",
                    before);
            jdbc.update("INSERT INTO exercise_catalog (id, name_it, name_en) VALUES (?, 'Prova', 'Test')", AFTER);
            UUID left = exercise(card, 1, before);
            UUID theirs = exercise(card, 2, "Barbell_Squat");
            UUID done = session(athlete, left, before);

            jdbc.execute(sql);

            assertThat(catalogOf(left)).isEqualTo(AFTER);
            assertThat(catalogOf(theirs)).as("un id della sorgente non si tocca").isEqualTo("Barbell_Squat");
            assertThat(jdbc.queryForObject("SELECT catalog_id FROM workout_exercise_notes WHERE id = ?", String.class,
                    done)).as("la seduta fatta segue la scheda").isEqualTo(AFTER);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise_catalog WHERE id = ?", Integer.class, before))
                    .as("l'id di prima non c'è più").isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM exercise_catalog WHERE id = ?", Integer.class, AFTER))
                    .isOne();

            jdbc.execute(sql);
            assertThat(catalogOf(left)).as("rieseguita non cambia niente").isEqualTo(AFTER);
        } finally {
            jdbc.update("DELETE FROM workout_sessions WHERE user_id = ?", athlete);
            jdbc.update("DELETE FROM training_plans WHERE id = ?", card);
            jdbc.update("DELETE FROM exercise_catalog WHERE id IN (?, ?)", before, AFTER);
        }
    }

    private static String theMigration() throws Exception {
        String sql = new ClassPathResource("db/migration/V228__the_retired_house_ids_leave.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        // Fuori da una migrazione SET LOCAL avvisa e basta: contano le istruzioni, dalla prima.
        return sql.substring(sql.indexOf("UPDATE training_plan_exercises"));
    }

    /** Il prefisso che la migrazione cerca, da {@code LIKE '…\_%'}. */
    private static String prefixOf(String sql) {
        Matcher like = Pattern.compile("LIKE '([a-z]+)\\\\_%'").matcher(sql);
        assertThat(like.find()).as("la migrazione cerca un prefisso").isTrue();
        return like.group(1) + "_";
    }

    private UUID exercise(UUID card, int position, String catalogId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by)
                VALUES (?, ?, ?, 'Prova', ?, 'CHOICE')
                """, id, card, position, catalogId);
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
                VALUES (?, ?, 1, 'Prova', ?, ?)
                """, note, session, line, catalogId);
        return note;
    }

    private String catalogOf(UUID exercise) {
        return jdbc.queryForObject("SELECT catalog_id FROM training_plan_exercises WHERE id = ?", String.class,
                exercise);
    }
}
