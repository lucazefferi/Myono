package app.myono.service;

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

import app.myono.dto.ExerciseKey;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanSet;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Una scheda scritta da Myono è come una scheda scritta nell'editor</b> (03/11, Luca, sulle schede che Myono scrive per un
 * piano: <i>«myono deve creare delle vere e proprie schede con l'editor, eseguibili. Lo strumento c'è già quindi
 * facciamoglielo usare»</i>). L'editor, a un esercizio che prende il nome, mette nelle serie senza carico i chili
 * dell'ultima volta che l'atleta l'ha fatto; le schede di Myono - il builder, quelle che mancano a un piano e dal 28/11 quelle della chat,
 * una strada sola ({@link TrainingPlanService#createBuilderPlans}) - nascevano tutte vuote. Un carico scritto dall'atleta
 * non si tocca, e un esercizio mai fatto resta da riempire.
 */
class AMyonoCardIsLikeAnEditorCardTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String SQUAT = "Barbell_Squat";

    private final UUID athlete = UUID.randomUUID();
    private final ExerciseHistory history = mock(ExerciseHistory.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
            mock(ApplicationEventPublisher.class), CatalogLinks.on(CATALOG), new GymCandidates(CATALOG), history,
            mock(app.myono.repository.MacroCycleDayRepository.class));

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
    @DisplayName("Myono: i chili dell'ultima volta nelle serie vuote, una lettura per esercizio; il carico scritto resta")
    void theLoadsOfLastTimeFillTheEmptySets() {
        when(history.lastLoads(eq(athlete), eq(ExerciseKey.ofLine(BENCH, "Panca piana con bilanciere", null))))
                .thenReturn(List.of(new BigDecimal("60"), new BigDecimal("65")));
        when(history.lastLoads(eq(athlete), eq(ExerciseKey.ofLine(SQUAT, "Squat con bilanciere", null)))).thenReturn(List.of());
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
        verify(history, times(1)).lastLoads(eq(athlete), eq(ExerciseKey.ofLine(BENCH, "Panca piana con bilanciere", null)));
    }

    /**
     * <b>«I chili anche in guidata»</b> (Luca, 03/11). La creazione guidata con una scheda sola non passa da
     * {@link TrainingPlanService#createBuilderPlans}: la proposta si apre nell'editor della creazione, e «Crea scheda» la
     * salva con {@link TrainingPlanService#createStarted}, che i chili dell'ultima volta non li metteva. La scheda di Myono
     * porta la sua spiegazione (il campo nascosto «Perché questa scheda», che c'è solo lì); una scheda scritta a mano no, e
     * resta com'era: i chili li prende all'esercizio che ha preso il nome nell'editor della scheda.
     */
    @Test
    @DisplayName("la guidata con una scheda sola: i chili dell'ultima volta nelle serie vuote; scritta a mano no")
    void theGuidedSingleCardCarriesTheLoadsToo() {
        when(history.lastLoads(eq(athlete), any())).thenReturn(List.of(new BigDecimal("60"), new BigDecimal("65")));

        assertThat(service.createStarted(athlete, form("Perché questa scheda: spinta e trazione."))).isPresent();
        ArgumentCaptor<TrainingPlan> guided = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(guided.capture());
        assertThat(guided.getValue().getExercises().get(0).getSets()).extracting(TrainingPlanSet::getWeightKg)
                .as("serie per serie; il carico scritto nella proposta resta")
                .containsExactly(new BigDecimal("60"), new BigDecimal("70"), null);

        org.mockito.Mockito.clearInvocations(plans);
        assertThat(service.createStarted(athlete, form(null))).isPresent();
        ArgumentCaptor<TrainingPlan> byHand = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(byHand.capture());
        assertThat(byHand.getValue().getExercises().get(0).getSets()).extracting(TrainingPlanSet::getWeightKg)
                .containsExactly(null, new BigDecimal("70"), null);
    }

    /** Il modulo di «Crea scheda»: una panca con tre serie, la seconda con 70 scritto; la spiegazione di Myono o niente. */
    private static app.myono.dto.PlanSaveForm form(String summary) {
        app.myono.dto.PlanSaveForm form = new app.myono.dto.PlanSaveForm();
        form.setName("Spinta");
        form.setSummary(summary);
        app.myono.dto.PlanSaveForm.ExerciseRow bench = new app.myono.dto.PlanSaveForm.ExerciseRow();
        bench.setName("Panca piana con bilanciere");
        bench.setCatalogId(BENCH);
        List<app.myono.dto.PlanSaveForm.SetRow> sets = new java.util.ArrayList<>();
        for (String kg : new String[] {null, "70", null}) {
            app.myono.dto.PlanSaveForm.SetRow set = new app.myono.dto.PlanSaveForm.SetRow();
            set.setReps("8");
            set.setWeightKg(kg);
            set.setRestSeconds("90");
            sets.add(set);
        }
        bench.setSets(sets);
        form.setExercises(List.of(bench));
        return form;
    }

    /**
     * Luca, 06/12: <i>«suddivisione "creata da te" "creata da myono" "importata"»</i>. Il modulo riempito da una foto porta
     * il campo nascosto {@code imported}, e la scheda nasce importata; senza, è dell'atleta; con la spiegazione di Myono
     * resta di Myono anche se il campo arriva.
     */
    @Test
    @DisplayName("una scheda letta da una foto nasce importata; una di Myono resta di Myono")
    void aPhotographedCardIsImported() {
        app.myono.dto.PlanSaveForm photographed = form(null);
        photographed.setImported(true);
        assertThat(service.createStarted(athlete, photographed)).isPresent();
        app.myono.dto.PlanSaveForm myono = form("Perché questa scheda.");
        myono.setImported(true);
        assertThat(service.createStarted(athlete, myono)).isPresent();
        assertThat(service.createStarted(athlete, form(null))).isPresent();

        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans, org.mockito.Mockito.times(3)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(TrainingPlan::isImported).containsExactly(true, false, false);
        assertThat(saved.getAllValues()).extracting(TrainingPlan::isMyonoWrote).containsExactly(false, true, false);
    }
}
