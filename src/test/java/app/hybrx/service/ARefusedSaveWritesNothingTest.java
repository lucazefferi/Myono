package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.hybrx.dto.PlanSaveForm;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.TrainingPlanSet;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * <b>Un salva con un valore fuori limite non scrive niente, e dice perché.</b>
 *
 * <p>La verifica nel browser del taglio 4a (26/09, D1): nel foglio «Modifica scheda» si svuota il
 * nome, si scrive 5000 nel campo kg di una serie da 62,5 e si preme «Aggiorna la scheda». Il foglio
 * si chiudeva con «Scheda salvata», il nome tornava quello di prima senza che niente lo dicesse, e
 * <b>il carico diventava vuoto</b>: {@code weight_kg} NULL, e il 62,5 che c'era perso. La causa era
 * la lettura dei numeri: fuori scala valeva «nessun carico», e il salva completo lo scriveva sulla
 * serie. E il «+» delle bozze arrivava a 22 serie, il salva ne teneva 20 e le altre sparivano sotto
 * lo stesso «salvata» (D2).
 *
 * <p>Il server è la fonte della verità: un valore fuori limite si rifiuta, non si tronca e non si
 * azzera; e il rifiuto non scrive niente, nemmeno i campi giusti accanto a quello sbagliato. Le
 * ripetizioni sono testo per costruzione («8-10», «max», «cedimento»): lì una parola si salva.
 */
class ARefusedSaveWritesNothingTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private TrainingPlanService service;
    private TrainingPlan plan;
    private TrainingPlanExercise bench;
    private TrainingPlanSet heavy;

    @BeforeEach
    void setUp() {
        TrainingPlanRepository plans = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.hybrx.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "Forza A");
        bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        heavy = bench.addSet(UUID.randomUUID(), "8", new BigDecimal("62.5"), (short) 90);
        when(plans.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    /** Il foglio com'è sullo schermo: il nome, la panca con la sua serie, i valori scritti. */
    private PlanSaveForm sheet(String name, String reps, String kg, String rest) {
        PlanSaveForm form = new PlanSaveForm();
        form.setName(name);
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(bench.getId());
        row.setName("Panca piana");
        PlanSaveForm.SetRow set = new PlanSaveForm.SetRow();
        set.setId(heavy.getId());
        set.setReps(reps);
        set.setWeightKg(kg);
        set.setRestSeconds(rest);
        row.setSets(new ArrayList<>(List.of(set)));
        form.setExercises(new ArrayList<>(List.of(row)));
        return form;
    }

    private void nothingWasWritten() {
        assertThat(plan.getName()).isEqualTo("Forza A");
        assertThat(heavy.getWeightKg()).as("il carico che c'era").isEqualByComparingTo("62.5");
        assertThat(heavy.getReps()).isEqualTo("8");
        assertThat(heavy.getRestSeconds()).isEqualTo((short) 90);
        assertThat(bench.getSets()).hasSize(1);
    }

    @Test
    @DisplayName("5000 kg si rifiuta, e il 62,5 che c'era resta")
    void aLoadOutOfScaleIsRefused() {
        Optional<TrainingPlanService.Refusal> refused =
                service.saveAll(ATHLETE, PLAN, sheet("Forza A bis", "10", "5000", "120"));

        assertThat(refused).as("il perché, e dove").isPresent();
        assertThat(refused.get().messageKey()).isEqualTo("plan.refused.weight");
        assertThat(refused.get().exerciseId()).as("l'esercizio da aprire").isEqualTo(bench.getId());
        nothingWasWritten();
    }

    @Test
    @DisplayName("un carico negativo o illeggibile pure")
    void aLoadThatIsNotALoadIsRefused() {
        for (String kg : new String[] {"-5", "abc", "1e-64000000", "12,,5"}) {
            assertThat(service.saveAll(ATHLETE, PLAN, sheet("Forza A", "8", kg, "90")))
                    .as(kg).map(TrainingPlanService.Refusal::messageKey).contains("plan.refused.weight");
            nothingWasWritten();
        }
    }

    @Test
    @DisplayName("un recupero fuori scala, o con i decimali, si rifiuta")
    void aRestOutOfScaleIsRefused() {
        for (String rest : new String[] {"99999", "3601", "90.5", "-15", "abc"}) {
            assertThat(service.saveAll(ATHLETE, PLAN, sheet("Forza A", "8", "62.5", rest)))
                    .as(rest).map(TrainingPlanService.Refusal::messageKey).contains("plan.refused.rest");
            nothingWasWritten();
        }
    }

    @Test
    @DisplayName("il nome della scheda svuotato si rifiuta, e non torna quello di prima in silenzio")
    void aBlankNameIsRefused() {
        for (String name : new String[] {"", "   "}) {
            Optional<TrainingPlanService.Refusal> refused =
                    service.saveAll(ATHLETE, PLAN, sheet(name, "10", "70", "120"));
            assertThat(refused).as("«" + name + "»")
                    .map(TrainingPlanService.Refusal::messageKey).contains("plan.refused.name");
            assertThat(refused.get().exerciseId()).as("il nome sta in cima al foglio").isNull();
            nothingWasWritten();
        }
    }

    @Test
    @DisplayName("un esercizio senza nome si rifiuta, e non diventa «Nuovo esercizio»")
    void aBlankExerciseNameIsRefused() {
        PlanSaveForm form = sheet("Forza A", "8", "62.5", "90");
        form.getExercises().get(0).setName(" ");
        assertThat(service.saveAll(ATHLETE, PLAN, form))
                .map(TrainingPlanService.Refusal::messageKey).contains("plan.refused.exerciseName");
        assertThat(bench.getName()).isEqualTo("Panca piana");
        nothingWasWritten();
    }

    @Test
    @DisplayName("un testo più lungo del campo si rifiuta, non si taglia")
    void aTextLongerThanItsFieldIsRefused() {
        assertThat(service.saveAll(ATHLETE, PLAN, sheet("x".repeat(121), "8", "62.5", "90")))
                .map(TrainingPlanService.Refusal::messageKey).contains("plan.refused.tooLong");
        assertThat(service.saveAll(ATHLETE, PLAN, sheet("Forza A", "8".repeat(21), "62.5", "90")))
                .map(TrainingPlanService.Refusal::messageKey).contains("plan.refused.tooLong");
        PlanSaveForm notes = sheet("Forza A", "8", "62.5", "90");
        notes.getExercises().get(0).setNotes("n".repeat(301));
        assertThat(service.saveAll(ATHLETE, PLAN, notes))
                .map(TrainingPlanService.Refusal::messageKey).contains("plan.refused.tooLong");
        nothingWasWritten();
    }

    /** D2: il salva teneva le prime venti e cancellava le altre, sotto «Scheda salvata». */
    @Test
    @DisplayName("ventuno serie si rifiutano invece di perderne una")
    void moreSetsThanASessionHoldsAreRefused() {
        PlanSaveForm form = sheet("Forza A", "8", "62.5", "90");
        List<PlanSaveForm.SetRow> sets = form.getExercises().get(0).getSets();
        while (sets.size() < WorkoutSessionService.MAX_SETS_PER_EXERCISE + 1) {
            PlanSaveForm.SetRow more = new PlanSaveForm.SetRow();
            more.setReps("8");
            sets.add(more);
        }
        assertThat(service.saveAll(ATHLETE, PLAN, form))
                .map(TrainingPlanService.Refusal::messageKey).contains("plan.set.full");
        nothingWasWritten();
    }

    @Test
    @DisplayName("trentuno esercizi pure")
    void moreExercisesThanASessionHoldsAreRefused() {
        PlanSaveForm form = sheet("Forza A", "8", "62.5", "90");
        while (form.getExercises().size() < WorkoutSessionService.MAX_EXERCISES_PER_SESSION + 1) {
            PlanSaveForm.ExerciseRow more = new PlanSaveForm.ExerciseRow();
            more.setName("Plank");
            form.getExercises().add(more);
        }
        assertThat(service.saveAll(ATHLETE, PLAN, form))
                .map(TrainingPlanService.Refusal::messageKey).contains("plan.exercise.full");
        assertThat(plan.getExercises()).hasSize(1);
        nothingWasWritten();
    }

    @Test
    @DisplayName("quello che sta nei limiti si salva: la virgola, una parola nelle ripetizioni, un campo vuoto")
    void whatFitsIsSaved() {
        assertThat(service.saveAll(ATHLETE, PLAN, sheet("Forza A bis", "cedimento", "70,5", "")))
                .isEmpty();
        assertThat(plan.getName()).isEqualTo("Forza A bis");
        assertThat(heavy.getReps()).isEqualTo("cedimento");
        assertThat(heavy.getWeightKg()).isEqualByComparingTo("70.5");

        assertThat(service.saveAll(ATHLETE, PLAN, sheet("Forza A", "8", "", "90"))).isEmpty();
        assertThat(heavy.getWeightKg()).as("un campo svuotato è un corpo libero, e si salva").isNull();
    }
}
