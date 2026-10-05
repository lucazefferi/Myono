package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ExerciseLoadPoint;
import app.hybrx.dto.LoadSet;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.service.TrainingPlanService;

/**
 * <b>Un esercizio porta il suo storico fra schede diverse</b> (05/10, lotto 6 del catalogo): la panca della scheda A e
 * quella della scheda B sono lo stesso esercizio, e il trend dei carichi le legge insieme. Le sedute di prima del
 * collegamento - la stessa voce di scheda, senza {@code catalog_id} - restano nel trend, e quelle di un altro atleta no.
 * Su PostgreSQL: le due query nuove le esegue il database vero.
 */
@SpringBootTest
@RequiresDocker
class AnExerciseKeepsItsHistoryAcrossCardsIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private WorkoutSessionRepository sessions;

    @Test
    @DisplayName("la panca da due schede, e quella di prima del collegamento; non quella di un altro atleta")
    void theHistoryFollowsTheExercise() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "across-cards");
        UUID other = app.hybrx.ItUsers.insert(jdbc, "across-other");
        UUID cardA = card(athlete, "Spinta A");
        UUID cardB = card(athlete, "Spinta B");
        UUID lineA = lineOf(cardA);
        UUID lineB = lineOf(cardB);
        UUID theirs = card(other, "Spinta");

        lift(athlete, cardA, lineA, null, "60", "2026-09-01T17:00:00Z");
        lift(athlete, cardA, lineA, BENCH, "70", "2026-09-10T17:00:00Z");
        lift(athlete, cardB, lineB, BENCH, "75", "2026-09-20T17:00:00Z");
        lift(other, theirs, lineOf(theirs), BENCH, "200", "2026-09-21T17:00:00Z");

        List<LoadSet> history = sessions.loadHistoryOfCatalogExercise(athlete, BENCH, lineA, PageRequest.of(0, 50));
        assertThat(history).extracting(set -> set.kg().stripTrailingZeros().toPlainString())
                .containsExactly("75", "70", "60");

        List<ExerciseLoadPoint> points = sessions.loadTrendOfExercises(athlete, cardA, List.of(BENCH),
                PageRequest.of(0, 50));
        assertThat(points).filteredOn(point -> point.belongsTo(BENCH, lineA))
                .extracting(point -> point.kg().stripTrailingZeros().toPlainString())
                .containsExactly("75", "70", "60");
        assertThat(sessions.loadTrendOfExercises(athlete, cardA, List.of(""), PageRequest.of(0, 50)))
                .as("senza esercizi collegati - una voce scollegata: tutte le sedute della scheda, per voce")
                .extracting(point -> point.kg().stripTrailingZeros().toPlainString())
                .containsExactly("70", "60");
    }

    private UUID card(UUID athlete, String name) {
        return plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft(name, null,
                List.of(new ScannedExercise("Panca piana con bilanciere", List.of(new ScannedSet("8", null, null)),
                        null, BENCH))))).orElseThrow().ids().get(0);
    }

    private UUID lineOf(UUID card) {
        return jdbc.queryForObject("SELECT id FROM training_plan_exercises WHERE plan_id = ?", UUID.class, card);
    }

    private void lift(UUID athlete, UUID card, UUID line, String catalogId, String kg, String when) {
        UUID session = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at)
                VALUES (?, ?, ?, 'Spinta', ?, ?)
                """, session, athlete, card, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, plan_exercise_id, catalog_id)
                VALUES (?, ?, 1, 'Panca', ?, ?)
                """, exercise, session, line, catalogId);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '5', ?::numeric, true)
                """, UUID.randomUUID(), exercise, kg);
    }
}
