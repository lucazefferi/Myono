package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.service.TrainingPlanService;

/**
 * <b>Gli esercizi con un carico sono quelli che l'atleta fa davvero</b> (05/10, lotto 3): la scheda nuova li preferisce
 * a parità di schema, per la continuità ({@code GymCandidates.score}). Una query per atleta, con la proprietà dentro:
 * il carico di un altro atleta non conta, una serie senza carico nemmeno.
 */
@SpringBootTest
@RequiresDocker
class ACardWithALoadIsWhatTheAthleteDoesIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String SQUAT = "Barbell_Squat";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private TrainingPlanRepository repository;

    @Test
    @DisplayName("contano gli esercizi del catalogo con un carico, dell'atleta, e nessun altro")
    void onlyTheAthletesLoadedExercisesCount() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "with-a-load");
        UUID other = app.myono.ItUsers.insert(jdbc, "another-load");
        card(athlete);
        card(other);
        load(athlete, BENCH, "80");
        load(athlete, SQUAT, "0");
        load(other, SQUAT, "100");

        assertThat(repository.catalogIdsWithALoad(athlete)).containsExactly(BENCH);
        assertThat(repository.catalogIdsWithALoad(other)).containsExactly(SQUAT);
        assertThat(repository.catalogIdsWithALoad(UUID.randomUUID())).isEmpty();
    }

    private void card(UUID athlete) {
        List<ScannedSet> sets = List.of(new ScannedSet("8", null, null), new ScannedSet("8", null, null));
        assertThat(plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Total body", null,
                List.of(new ScannedExercise("Panca piana con bilanciere", sets, null, BENCH),
                        new ScannedExercise("Squat con bilanciere", sets, null, SQUAT),
                        new ScannedExercise("Un esercizio mio", sets, null, null)))))).isPresent();
    }

    private void load(UUID athlete, String catalogId, String kg) {
        jdbc.update("""
                UPDATE training_plan_sets s SET weight_kg = ?::numeric
                FROM training_plan_exercises e JOIN training_plans p ON p.id = e.plan_id
                WHERE s.exercise_id = e.id AND p.user_id = ? AND e.catalog_id = ?
                """, kg, athlete, catalogId);
    }
}
