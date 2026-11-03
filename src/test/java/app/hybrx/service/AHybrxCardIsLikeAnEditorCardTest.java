package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import app.hybrx.dto.ExerciseKey;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanSet;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Una scheda scritta da Hybrx è come una scheda scritta nell'editor</b> (03/11, Luca, sulle schede che Hybrx scrive per un
 * piano: <i>«hybrx deve creare delle vere e proprie schede con l'editor, eseguibili. Lo strumento c'è già quindi
 * facciamoglielo usare»</i>). L'editor, a un esercizio che prende il nome, mette nelle serie senza carico i chili
 * dell'ultima volta che l'atleta l'ha fatto; le schede di Hybrx - il builder e quelle che mancano a un piano, una strada sola
 * ({@link TrainingPlanService#createBuilderPlans}) - nascevano tutte vuote. Un carico scritto dall'atleta non si tocca, un
 * esercizio mai fatto resta da riempire, e la chat continua a non scriverne.
 */
class AHybrxCardIsLikeAnEditorCardTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.hybrx.TestJson.mapper());
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String SQUAT = "Barbell_Squat";

    private final UUID athlete = UUID.randomUUID();
    private final ExerciseHistory history = mock(ExerciseHistory.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
            mock(ApplicationEventPublisher.class), CatalogLinks.on(CATALOG), new GymCandidates(CATALOG), history,
            mock(app.hybrx.repository.MacroCycleDayRepository.class));

    private static List<ScannedSet> three(BigDecimal first) {
        return List.of(new ScannedSet("8", first, (short) 90), new ScannedSet("8", null, (short) 90),
                new ScannedSet("8", null, (short) 90));
    }

    @SuppressWarnings("unchecked")
    private List<TrainingPlan> saved() {
        ArgumentCaptor<List<TrainingPlan>> written = ArgumentCaptor.forClass(List.class);
        verify(plans).saveAll(written.capture());
        return written.getValue();
    }

    @Test
    @DisplayName("Hybrx: i chili dell'ultima volta nelle serie vuote, una lettura per esercizio; il carico scritto resta")
    void theLoadsOfLastTimeFillTheEmptySets() {
        when(history.lastLoads(eq(athlete), eq(ExerciseKey.ofLine(BENCH, "Panca piana con bilanciere"))))
                .thenReturn(List.of(new BigDecimal("60"), new BigDecimal("65")));
        when(history.lastLoads(eq(athlete), eq(ExerciseKey.ofLine(SQUAT, "Squat con bilanciere")))).thenReturn(List.of());
        ScannedExercise bench = new ScannedExercise("Panca piana con bilanciere", three(null), null, BENCH);
        ScannedExercise benchTyped = new ScannedExercise("Panca piana con bilanciere", three(new BigDecimal("70")), null,
                BENCH);
        ScannedExercise squat = new ScannedExercise("Squat con bilanciere", three(null), null, SQUAT);

        assertThat(service.createBuilderPlans(athlete, List.of(
                new TrainingPlanService.CoachPlanDraft("Total body A", "Perché", List.of(bench, squat)),
                new TrainingPlanService.CoachPlanDraft("Total body B", "Perché", List.of(benchTyped))))).isPresent();

        List<TrainingPlan> written = saved();
        assertThat(written.get(0).getExercises().get(0).getSets()).extracting(TrainingPlanSet::getWeightKg)
                .as("serie per serie, e la terza, che l'ultima volta non c'era, resta da riempire")
                .containsExactly(new BigDecimal("60"), new BigDecimal("65"), null);
        assertThat(written.get(0).getExercises().get(1).getSets()).extracting(TrainingPlanSet::getWeightKg)
                .as("mai fatto: da riempire").containsOnlyNulls();
        assertThat(written.get(1).getExercises().get(0).getSets()).extracting(TrainingPlanSet::getWeightKg)
                .as("il carico scritto dall'atleta non si tocca, le altre serie sì")
                .containsExactly(new BigDecimal("70"), new BigDecimal("65"), null);
        assertThat(written.get(0).getExercises().get(0).getSets()).extracting(TrainingPlanSet::getRestSeconds)
                .as("il recupero com'era").containsOnly((short) 90);
        verify(history, times(1)).lastLoads(eq(athlete), eq(ExerciseKey.ofLine(BENCH, "Panca piana con bilanciere")));
    }

    @Test
    @DisplayName("la chat: nessun carico, nemmeno quello dell'ultima volta")
    void theChatStillWritesNoLoad() {
        when(history.lastLoads(any(), any())).thenReturn(List.of(new BigDecimal("60")));

        service.createCoachPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", List.of(
                new ScannedExercise("Panca piana con bilanciere", three(null), null, BENCH)))));

        assertThat(saved().get(0).getExercises().get(0).getSets()).extracting(TrainingPlanSet::getWeightKg)
                .containsOnlyNulls();
    }
}
