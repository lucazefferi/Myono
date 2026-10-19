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
import app.hybrx.dto.PastSwapSet;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.service.TrainingPlanService;

/**
 * Le sostituzioni passate di una scheda, su PostgreSQL (19/10, la sostituzione dell'ultima volta): solo le righe che hanno
 * preso il posto di una di queste voci, in sedute finite di questa scheda e di questo atleta, dalla seduta più recente e
 * serie per serie. Non una riga fatta com'era nella scheda, non una seduta ancora aperta, non un'altra scheda, non un altro
 * atleta.
 */
@SpringBootTest
@RequiresDocker
class PastSwapsOfAPlanIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private TrainingPlanService plans;

    @Test
    @DisplayName("le righe sostituite della voce, dalla seduta più recente, serie per serie; e nient'altro")
    void onlyTheSwapsOfThisCard() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "past-swaps");
        UUID other = app.hybrx.ItUsers.insert(jdbc, "past-swaps-other");
        UUID card = card(athlete, "Spalle");
        UUID otherCard = card(athlete, "Spalle B");
        UUID line = jdbc.queryForObject("SELECT id FROM training_plan_exercises WHERE plan_id = ?", UUID.class, card);

        UUID older = lift(athlete, card, line, "Alzate laterali con manubri", "Alzate laterali", "2026-10-05T17:00:00Z", true);
        set(older, 1, "6", true);
        UUID newer = lift(athlete, card, line, "Alzate laterali ai cavi", "Alzate laterali", "2026-10-12T17:00:00Z", true);
        set(newer, 2, "10", true);
        set(newer, 1, "7.5", true);
        set(newer, 3, "10", false);
        set(lift(athlete, card, line, "Alzate laterali", null, "2026-10-14T17:00:00Z", true), 1, "8", true);
        set(lift(athlete, card, line, "Alzate laterali al TRX", "Alzate laterali", "2026-10-16T17:00:00Z", false), 1, "0", true);
        set(lift(athlete, otherCard, line, "Alzate laterali da seduto", "Alzate laterali", "2026-10-15T17:00:00Z", true),
                1, "5", true);
        set(lift(other, null, line, "Alzate laterali di un altro", "Alzate laterali", "2026-10-15T17:00:00Z", true),
                1, "5", true);

        List<PastSwapSet> past = sessions.pastSwapsOfPlan(athlete, card, List.of(line), PageRequest.of(0, 50));

        assertThat(past).extracting(PastSwapSet::exerciseName).containsExactly("Alzate laterali ai cavi",
                "Alzate laterali ai cavi", "Alzate laterali ai cavi", "Alzate laterali con manubri");
        assertThat(past.subList(0, 3)).as("serie per serie, spuntate o no")
                .extracting(set -> set.position() + ":" + set.weightKg().stripTrailingZeros().toPlainString() + ":"
                        + set.completed())
                .containsExactly("1:7.5:true", "2:10:true", "3:10:false");
        assertThat(past).allSatisfy(set -> assertThat(set.planExerciseId()).isEqualTo(line));
        assertThat(sessions.pastSwapsOfPlan(athlete, card, List.of(UUID.randomUUID()), PageRequest.of(0, 50)))
                .as("un'altra voce").isEmpty();
    }

    private UUID card(UUID athlete, String name) {
        return plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft(name, null,
                List.of(new ScannedExercise("Alzate laterali", List.of(new ScannedSet("12", null, null)), null)))))
                .orElseThrow().ids().get(0);
    }

    /** Una seduta di questa scheda, finita o no, con una riga della voce; la riga, per aggiungerle serie. */
    private UUID lift(UUID athlete, UUID card, UUID line, String name, String replacedFrom, String when, boolean finished) {
        UUID session = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at)
                VALUES (?, ?, ?, 'Spalle', ?, ?)
                """, session, athlete, card, Timestamp.from(started),
                finished ? Timestamp.from(started.plusSeconds(3600)) : null);
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, plan_exercise_id, replaced_from)
                VALUES (?, ?, 1, ?, ?, ?)
                """, exercise, session, name, line, replacedFrom);
        return exercise;
    }

    private void set(UUID exercise, int position, String kg, boolean done) {
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, ?, '10', ?::numeric, ?)
                """, UUID.randomUUID(), exercise, position, kg, done);
    }
}
