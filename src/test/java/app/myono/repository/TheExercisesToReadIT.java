package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.ExerciseLoad;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.service.TrainingPlanService;

/**
 * Chi è da leggere lo dice il database vero: mai letti, o rinominati da quando lo sono stati.
 *
 * <p>La query confronta due colonne della stessa riga ({@code read_name <> name}) e salta il
 * segnaposto: la forma di condizione che un mock non esegue mai. E la proprietà è nella query - un
 * altro atleta non compare.
 */
@SpringBootTest
@RequiresDocker
class TheExercisesToReadIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanRepository plans;
    @Autowired private TrainingPlanExerciseRepository exercises;
    @Autowired private TransactionTemplate transactions;

    private UUID athlete;
    private UUID other;

    private UUID user(String tag) {
        return app.myono.ItUsers.insert(jdbc, tag);
    }

    @BeforeEach
    void twoAthletes() {
        jdbc.update("DELETE FROM users");
        athlete = user("legs");
        other = user("other");
    }

    private List<String> toRead(UUID who) {
        return transactions.execute(status -> exercises.toRead(who,
                        TrainingPlanService.NEW_EXERCISE_NAME, PageRequest.of(0, 40)).stream()
                .map(TrainingPlanExercise::getName).toList());
    }

    @Test
    @DisplayName("si rilegge solo l'esercizio rinominato, non la scheda")
    void onlyTheRenamedExerciseIsRead() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), athlete, "Gambe A");
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca", null);
        plan.addExercise(UUID.randomUUID(), TrainingPlanService.NEW_EXERCISE_NAME, null);
        // Letti per intero, zone comprese (V200, 04/11): un esercizio letto senza le zone si rilegge una volta, e lo prova
        // TheZonesOfAnExerciseAreReadOnceIT. Qui le zone vuote: «letto, non si sa».
        squat.read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat", java.util.Set.of());
        bench.read("Panca", ExerciseLoad.UPPER, null, java.util.Set.of());
        plans.save(plan);
        TrainingPlan elsewhere = new TrainingPlan(UUID.randomUUID(), other, "Altro");
        elsewhere.addExercise(UUID.randomUUID(), "Affondi", null);
        plans.save(elsewhere);

        assertThat(toRead(athlete)).as("tutto letto, il segnaposto non conta").isEmpty();

        transactions.executeWithoutResult(status -> plans.findByIdAndUserId(plan.getId(), athlete)
                .flatMap(p -> p.exercise(bench.getId()))
                .ifPresent(e -> e.update("Stacco rumeno", null)));

        assertThat(toRead(athlete)).containsExactly("Stacco rumeno");
        assertThat(toRead(other)).containsExactly("Affondi");

        // Le maiuscole non sono un nome nuovo (Luca, 05/10): la query dice quello che dice needsReading.
        transactions.executeWithoutResult(status -> plans.findByIdAndUserId(plan.getId(), athlete)
                .flatMap(p -> p.exercise(squat.getId()))
                .ifPresent(e -> e.update("SQUAT", null)));
        assertThat(toRead(athlete)).containsExactly("Stacco rumeno");
    }

    @Test
    @DisplayName("gli esercizi di una scheda si leggono solo per il suo atleta")
    void theOwnerIsInTheQuery() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), athlete, "Gambe A");
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        plans.save(plan);

        List<TrainingPlanExercise> seenByOther = transactions.execute(status ->
                exercises.inPlans(other, List.of(plan.getId())));
        List<TrainingPlanExercise> ownedByOther = transactions.execute(status ->
                exercises.findOwned(other, List.of(squat.getId())));
        List<TrainingPlanExercise> seenByAthlete = transactions.execute(status ->
                exercises.inPlans(athlete, List.of(plan.getId())));
        assertThat(seenByOther).isEmpty();
        assertThat(ownedByOther).isEmpty();
        assertThat(seenByAthlete).hasSize(1);
    }

    /**
     * L'impronta della scheda del giorno sui riquadri della Home (13/11, DA-FARE §58): per ogni scheda l'ultima modifica, quanti
     * esercizi e quanti già letti, contati dal database. Una scheda senza esercizi c'è lo stesso, con zero e zero; quella di un
     * altro atleta no, anche con il suo id.
     */
    @Test
    @DisplayName("le edizioni delle schede: esercizi e letti contati dal database, solo dell'atleta")
    void theEditionsAreCountedByTheDatabase() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), athlete, "Gambe A");
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        plan.addExercise(UUID.randomUUID(), "Affondi", null);
        squat.read("Squat", ExerciseLoad.HEAVY_LEGS, null, java.util.Set.of());
        plans.save(plan);
        TrainingPlan empty = plans.save(new TrainingPlan(UUID.randomUUID(), athlete, "Vuota"));
        TrainingPlan elsewhere = new TrainingPlan(UUID.randomUUID(), other, "Altro");
        elsewhere.addExercise(UUID.randomUUID(), "Panca", null);
        plans.save(elsewhere);

        java.util.Map<UUID, List<Object>> byId = new java.util.HashMap<>();
        for (Object[] row : plans.editionsOf(athlete, List.of(plan.getId(), empty.getId(), elsewhere.getId()))) {
            byId.put((UUID) row[0], List.of(row[2], row[3]));
        }
        assertThat(byId).containsOnlyKeys(plan.getId(), empty.getId());
        assertThat(byId.get(plan.getId())).containsExactly(2L, 1L);
        assertThat(byId.get(empty.getId())).containsExactly(0L, 0L);
    }
}
