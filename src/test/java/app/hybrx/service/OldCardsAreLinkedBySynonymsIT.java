package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;

/**
 * <b>Le schede e le sedute di prima del catalogo si collegano con i sinonimi</b> (05/10, lotto 5, §7.4 punto 3). Su
 * PostgreSQL, con più righe e fette da due: tre «Bench press» su una scheda sono tre righe in due fette, e il conto è
 * quello delle righe. Un nome che non è un sinonimo resta libero, quello che l'atleta ha scollegato non si tocca - e
 * nemmeno le sue sedute -, una seduta sostituita con un esercizio più leggero resta per il suo nome, e un secondo giro
 * non scrive niente.
 */
@SpringBootTest
@RequiresDocker
class OldCardsAreLinkedBySynonymsIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private CatalogBackfill backfill;

    @Test
    @DisplayName("i sinonimi si collegano a fette; il nome libero, lo scollegato e il sostituito no; il secondo giro, niente")
    void oldRowsAreLinkedBySynonyms() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "backfill");
        List<ScannedSet> sets = List.of(new ScannedSet("8", null, null));
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Bench press", sets, null), new ScannedExercise("Bench press", sets, null),
                        new ScannedExercise("Bench press", sets, null), new ScannedExercise("Panca mia", sets, null),
                        new ScannedExercise("Bench press", sets, null))))).orElseThrow().ids().get(0);
        // Come prima del catalogo: nessun collegamento. E l'ultima l'ha scollegata l'atleta.
        jdbc.update("UPDATE training_plan_exercises SET catalog_id = NULL, catalog_linked_by = NULL WHERE plan_id = ?",
                card);
        jdbc.update("""
                UPDATE training_plan_exercises SET catalog_linked_by = 'ATHLETE'
                 WHERE plan_id = ? AND position = (SELECT max(position) FROM training_plan_exercises WHERE plan_id = ?)
                """, card, card);
        UUID session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Spinta', ?, ?)
                """, session, athlete, Timestamp.from(Instant.parse("2026-09-01T17:00:00Z")),
                Timestamp.from(Instant.parse("2026-09-01T18:00:00Z")));
        note(session, 1, "Bench press", null, null);
        note(session, 2, "Bench press", null, null);
        note(session, 3, "Bench press", "Panca piana", null);
        // Una seduta della voce che l'atleta ha scollegato: resta libera come lei (scan del ramo, 05/10).
        UUID unlinkedLine = jdbc.queryForObject(
                "SELECT id FROM training_plan_exercises WHERE plan_id = ? AND catalog_linked_by = 'ATHLETE'",
                UUID.class, card);
        note(session, 4, "Bench press", null, unlinkedLine);

        CatalogBackfill.Linked first = backfill.link(2);

        assertThat(first.cards()).isGreaterThanOrEqualTo(3);
        assertThat(first.sessions()).isGreaterThanOrEqualTo(2);
        assertThat(jdbc.queryForList("""
                SELECT name, catalog_id, catalog_linked_by FROM training_plan_exercises WHERE plan_id = ? ORDER BY position
                """, card)).extracting(row -> row.get("catalog_id"), row -> row.get("catalog_linked_by"))
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(BENCH, "ALIAS"),
                        org.assertj.core.groups.Tuple.tuple(BENCH, "ALIAS"),
                        org.assertj.core.groups.Tuple.tuple(BENCH, "ALIAS"),
                        org.assertj.core.groups.Tuple.tuple(null, null),
                        org.assertj.core.groups.Tuple.tuple(null, "ATHLETE"));
        assertThat(jdbc.queryForList("SELECT catalog_id FROM workout_exercise_notes WHERE session_id = ? ORDER BY position",
                String.class, session)).containsExactly(BENCH, BENCH, null, null);

        assertThat(backfill.link(2)).as("un secondo giro non trova niente").isEqualTo(new CatalogBackfill.Linked(0, 0));
    }

    private void note(UUID session, int position, String name, String replacedFrom, UUID line) {
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, replaced_from,
                                                    plan_exercise_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), session, position, name, replacedFrom, line);
    }
}
