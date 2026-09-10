package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.hybrx.model.TrainingPlan;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Quante serie ha un esercizio appena aggiunto.
 *
 * <p><i>"Quando inserisco un nuovo esercizio deve esserci un comando rapido per impostare
 * immediatamente il numero di serie senza dover ogni volta cliccare aggiungi serie"</i>. Tre serie
 * erano tre pressioni e tre giri sul server, ognuno per creare una riga vuota identica alle altre.
 *
 * <p>Un test che esegue il metodo e guarda le serie che ne escono, non che legge il sorgente per
 * vedere se una riga c'e'. Due correzioni di fila, in questo stesso progetto, sono state spedite
 * rotte con dei test verdi che leggevano il file: la riga c'era, ed era sbagliata.
 */
class QuickSetsOnNewExerciseTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private TrainingPlanRepository plans;
    private TrainingPlanService service;
    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        plans = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod());
        plan = new TrainingPlan(PLAN, ATHLETE, "Push Day");
        // Solo questa coppia risponde: la proprieta' sta dentro alla query, quindi la scheda di un
        // altro atleta non e' semplicemente trovata e il metodo non scrive niente.
        when(plans.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    @Test
    @DisplayName("il numero chiesto e' il numero di serie che nascono con l'esercizio")
    void createsTheSetsAsked() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, 3);

        assertThat(plan.getExercises()).hasSize(1);
        assertThat(plan.getExercises().get(0).getSets())
                .as("tre serie in una pressione sola")
                .hasSize(3);
    }

    @Test
    @DisplayName("le righe nascono vergini: ripetizioni, carico e recupero tutti vuoti")
    void theSetsAreBlankRightThrough() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, 2);

        assertThat(plan.getExercises().get(0).getSets()).allSatisfy(set -> {
            assertThat(set.getReps()).isNull();
            assertThat(set.getWeightKg()).isNull();
            assertThat(set.getRestSeconds())
                    .as("il recupero del manuale arriva al salvataggio, non prima:"
                            + " tre righe che dicono solo 90s non sono tre serie")
                    .isNull();
        });
        assertThat(plan.getExercises().get(0).getSets())
                .allMatch(set -> set.getRestSeconds() == null);
    }

    @Test
    @DisplayName("il + apre una riga vergine in fondo, senza portare campi")
    void thePlusOpensOneMoreBlankRow() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, 1);
        service.addSet(ATHLETE, PLAN, plan.getExercises().get(0).getId());

        assertThat(plan.getExercises().get(0).getSets()).hasSize(2);
        assertThat(plan.getExercises().get(0).getSets().get(1).getRestSeconds())
                .as("vergine come quelle aperte dal contatore")
                .isNull();
    }

    @Test
    @DisplayName("nessun numero vuol dire nessuna serie, com'era prima del campo")
    void noneWhenNotAsked() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, null);

        assertThat(plan.getExercises().get(0).getSets()).isEmpty();
    }

    @Test
    @DisplayName("un numero assurdo si taglia al massimo della scheda, non diventa un errore")
    void clampsInsteadOfRefusing() {
        service.addExercise(ATHLETE, PLAN, "Panca piana", null, 900);
        service.addExercise(ATHLETE, PLAN, "Squat", null, -4);

        assertThat(plan.getExercises().get(0).getSets()).hasSize(12);
        assertThat(plan.getExercises().get(1).getSets()).isEmpty();
    }
}
