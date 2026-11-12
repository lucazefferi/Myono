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
import app.myono.model.WorkoutSession;

/**
 * La storia del consiglio di salire di carico su PostgreSQL (02/11, {@code finishedWithExercises}): le sedute finite
 * dell'atleta che hanno l'esercizio, <b>da ogni scheda</b>, dalla più recente, a pagine. Non una seduta aperta, non una
 * senza quell'esercizio, non una di un altro atleta; l'esercizio scritto a mano si ritrova senza maiuscole né spazi.
 */
@SpringBootTest
@RequiresDocker
class TheRaiseReadsTheExerciseFromEveryPlanIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final List<String> NOTHING = List.of("");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;

    @Test
    @DisplayName("le sedute finite con l'esercizio, da ogni scheda, dalla piu' recente; non le altre")
    void theSessionsWithTheExerciseComeFromEveryPlan() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "raise-" + UUID.randomUUID());
        UUID other = app.myono.ItUsers.insert(jdbc, "raise-other-" + UUID.randomUUID());
        UUID push = plan(athlete, "Spinta");
        UUID full = plan(athlete, "Total body");

        UUID oldest = session(athlete, push, "2026-10-20T17:00:00Z", true);
        exercise(oldest, "Panca piana con bilanciere", BENCH);
        UUID fromTheOtherPlan = session(athlete, full, "2026-10-24T17:00:00Z", true);
        exercise(fromTheOtherPlan, "Panca piana con bilanciere", BENCH);
        UUID handWritten = session(athlete, full, "2026-10-26T17:00:00Z", true);
        exercise(handWritten, "  Curl Con Manubri ", null);
        UUID newest = session(athlete, push, "2026-10-28T17:00:00Z", true);
        exercise(newest, "Panca piana con bilanciere", BENCH);

        exercise(session(athlete, push, "2026-10-30T17:00:00Z", false), "Panca piana con bilanciere", BENCH);
        exercise(session(athlete, full, "2026-10-29T17:00:00Z", true), "Squat", "Barbell_Squat");
        exercise(session(other, plan(other, "Sua"), "2026-10-29T17:00:00Z", true), "Panca piana con bilanciere",
                BENCH);

        List<WorkoutSession> read = sessions.finishedWithExercises(athlete, List.of(BENCH),
                List.of("curl con manubri"), PageRequest.of(0, 30));
        assertThat(read).extracting(WorkoutSession::getId)
                .containsExactly(newest, handWritten, fromTheOtherPlan, oldest);
        assertThat(read.get(0).getExercises()).as("con i suoi esercizi").hasSize(1);

        assertThat(sessions.finishedWithExercises(athlete, List.of(BENCH), NOTHING, PageRequest.of(0, 2)))
                .as("a pagine, dalla piu' recente").extracting(WorkoutSession::getId)
                .containsExactly(newest, fromTheOtherPlan);
    }

    private UUID plan(UUID athlete, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, ?)", id, athlete, name);
        return id;
    }

    private UUID session(UUID athlete, UUID card, String when, boolean finished) {
        UUID id = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at)
                VALUES (?, ?, ?, 'Scheda', ?, ?)
                """, id, athlete, card, Timestamp.from(started),
                finished ? Timestamp.from(started.plusSeconds(3600)) : null);
        return id;
    }

    private void exercise(UUID session, String name, String catalogId) {
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id)
                VALUES (?, ?, 1, ?, ?)
                """, UUID.randomUUID(), session, name, catalogId);
    }
}
