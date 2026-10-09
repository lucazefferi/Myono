package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.TrainingPlanSet;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Un esercizio appena aggiunto nasce già con la sua serie.
 *
 * <p><b>Tre forme in tre mesi, una regola sola.</b> Prima un contatore — «quante serie?» — che
 * apriva quel numero di righe vuote da riempire una per una; poi il modulo della creazione guidata,
 * con nome, note e le serie già scritte dentro; e adesso nessun modulo: <i>"aggiungi esercizio deve
 * creare direttamente una nuova card con nome Nuovo esercizio con una serie vuota, se la apri puoi
 * modificarla"</i>.
 *
 * <p>La regola sopravvissuta a tutte e tre è che <b>l'esercizio arriva utilizzabile in una pressione
 * sola</b>: con la sua riga già lì, senza che il primo gesto dopo averlo creato debba essere sempre
 * lo stesso — aggiungere la serie.
 *
 * <p>Un test che <b>esegue</b> il metodo e guarda cosa ne esce, non che legge il sorgente per vedere
 * se una riga c'è. Due correzioni di fila, in questo stesso progetto, sono state spedite rotte con
 * dei test verdi che leggevano il file: la riga c'era, ed era sbagliata.
 */
class SetsArriveWithTheExerciseTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private TrainingPlanRepository plans;
    private TrainingPlanService service;
    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        plans = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                org.mockito.Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.hybrx.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "Push Day");
        // Solo questa coppia risponde: la proprieta' sta dentro alla query, quindi la scheda di un
        // altro atleta non e' semplicemente trovata e il metodo non scrive niente.
        when(plans.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    private TrainingPlanExercise added() {
        service.addExercise(ATHLETE, PLAN);
        assertThat(plan.getExercises()).hasSize(1);
        return plan.getExercises().get(0);
    }

    @Test
    @DisplayName("nasce «Nuovo esercizio», che e' un nome che chiede di essere cambiato")
    void itIsBornWithANameThatAsksToBeChanged() {
        assertThat(added().getName()).isEqualTo("Nuovo esercizio");
    }

    /**
     * Una serie, e vuota. I numeri sono esattamente ciò che l'atleta sta per scrivere, ed è già il
     * contenuto normale di una scheda appena nata; zero serie invece sarebbe una carta che non dice
     * niente, con sotto sempre lo stesso primo gesto da fare.
     */
    @Test
    @DisplayName("e con dentro una serie sola, vuota")
    void itIsBornWithOneEmptySet() {
        TrainingPlanExercise exercise = added();

        assertThat(exercise.getSets()).hasSize(1);
        TrainingPlanSet set = exercise.getSets().get(0);
        assertThat(set.getReps()).isNull();
        assertThat(set.getWeightKg()).isNull();
        assertThat(set.getRestSeconds()).isNull();
        assertThat(exercise.getNotes()).as("e nessuna nota inventata").isNull();
    }

    /**
     * La proprietà sta dentro alla query: la scheda di un altro atleta non viene trovata, quindi il
     * metodo non scrive niente invece di scrivere altrove.
     */
    @Test
    @DisplayName("sulla scheda di un altro atleta non succede niente")
    void someoneElsesPlanIsNotTouched() {
        service.addExercise(UUID.randomUUID(), PLAN);

        assertThat(plan.getExercises()).isEmpty();
    }
}
