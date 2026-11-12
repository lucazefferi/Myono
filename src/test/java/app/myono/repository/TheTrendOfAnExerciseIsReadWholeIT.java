package app.myono.repository;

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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.TrendSet;

/**
 * La lettura dell'andamento per il coach (31/10, {@code ExerciseTrends}) su PostgreSQL: le serie delle sedute finite, anche
 * quelle non spuntate, con la nota scritta sotto l'esercizio e i recuperi; senza le sedute ancora aperte, senza un
 * esercizio alleggerito per un dolore e senza uno lasciato fuori. E le note di fine seduta di una scheda.
 */
@SpringBootTest
@RequiresDocker
class TheTrendOfAnExerciseIsReadWholeIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final List<String> NOTHING = List.of("");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;

    @Test
    @DisplayName("le serie e le note delle sedute finite; non quelle aperte, alleggerite o lasciate fuori")
    void theTrendRowsAreTheRightOnes() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "trend-" + UUID.randomUUID());
        UUID card = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", card, athlete);
        UUID done = session(athlete, card, "2026-10-20T17:00:00Z", true, "Stanco, dormito poco");
        UUID bench = exercise(done, "Panca piana con bilanciere", "spalla che tira", false, false);
        set(bench, 1, "80", true, 150, 120);
        set(bench, 2, "80", false, null, 120);
        exercise(session(athlete, card, "2026-10-27T17:00:00Z", false, null), "Panca piana con bilanciere", null,
                false, false);
        UUID eased = exercise(session(athlete, card, "2026-10-24T17:00:00Z", true, null), "Panca piana con bilanciere",
                null, true, false);
        set(eased, 1, "50", true, null, null);
        UUID out = exercise(session(athlete, card, "2026-10-25T17:00:00Z", true, null), "Panca piana con bilanciere",
                null, false, true);
        set(out, 1, "40", true, null, null);

        List<TrendSet> rows = sessions.trendOfExercises(athlete, List.of(BENCH), NOTHING, PageRequest.of(0, 50));
        assertThat(rows).extracting(row -> row.kg().stripTrailingZeros().toPlainString()).containsExactly("80", "80");
        assertThat(rows).extracting(TrendSet::completed).containsExactly(true, false);
        assertThat(rows.get(0).note()).isEqualTo("spalla che tira");
        assertThat(rows.get(0).restSeconds()).isEqualTo((short) 150);
        assertThat(rows.get(0).plannedRestSeconds()).isEqualTo((short) 120);

        assertThat(sessions.notedSessionsOfPlan(athlete, card, PageRequest.of(0, 3)))
                .extracting(app.myono.model.WorkoutSession::getNotes).containsExactly("Stanco, dormito poco");
    }

    private UUID session(UUID athlete, UUID card, String when, boolean finished, String notes) {
        UUID id = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at, notes)
                VALUES (?, ?, ?, 'Spinta', ?, ?, ?)
                """, id, athlete, card, Timestamp.from(started),
                finished ? Timestamp.from(started.plusSeconds(3600)) : null, notes);
        return id;
    }

    private UUID exercise(UUID session, String name, String note, boolean painEased, boolean leftOut) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id, note, pain_eased,
                                                    left_out)
                VALUES (?, ?, 1, ?, ?, ?, ?, ?)
                """, id, session, name, BENCH, note, painEased ? Boolean.TRUE : null, leftOut);
        return id;
    }

    private void set(UUID exercise, int position, String kg, boolean done, Integer rest, Integer planned) {
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed, rest_seconds,
                                              planned_rest_seconds)
                VALUES (?, ?, ?, '6', ?::numeric, ?, ?, ?)
                """, UUID.randomUUID(), exercise, position, kg, done, rest, planned);
    }
}
