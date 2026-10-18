package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.dto.LoggedLoad;
import app.hybrx.dto.PlanSaveForm;
import app.hybrx.model.CatalogLinkedBy;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.TrainingPlanSet;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Un esercizio già fatto torna sulla scheda con i chili dell'ultima volta</b> (Luca, 05/10: <i>«se dovessi inserire
 * nuovamente panca avrei già dei dati»</i>). Quando una riga diventa un esercizio - «Sostituisci», o la carta «Nuovo
 * esercizio» che prende un nome - le serie senza carico prendono quelli dell'ultima seduta di quell'esercizio, serie per
 * serie: una piramide resta una piramide (critica dell'architetto). Mai sopra a un carico scritto, e non a ogni
 * rinomina: «Squat» salvato a metà e poi finito in «Squat bulgaro» non deve tenere i 120 dello squat.
 */
class TheLastLoadsComeBackTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String SQUAT = "Barbell_Squat";
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.hybrx.TestJson.mapper());
    private static final GymCandidates CANDIDATES = new GymCandidates(CATALOG);

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
            mock(ApplicationEventPublisher.class), CatalogLinks.on(CATALOG), CANDIDATES, new ExerciseHistory(sessions),
                org.mockito.Mockito.mock(app.hybrx.repository.MacroCycleDayRepository.class));

    /** L'ultima volta di un esercizio: tre serie in una seduta, e una seduta più vecchia sotto. */
    private void lastTime(String catalogId, String... kgs) {
        UUID session = UUID.randomUUID();
        UUID row = UUID.randomUUID();
        List<LoggedLoad> loads = new ArrayList<>();
        for (String kg : kgs) {
            loads.add(new LoggedLoad(session, row, new BigDecimal(kg)));
        }
        loads.add(new LoggedLoad(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("40")));
        when(sessions.lastLoadsOfExercises(eq(ATHLETE), eq(List.of(catalogId)), any(), any())).thenReturn(loads);
    }

    private static List<String> loads(TrainingPlanExercise exercise) {
        return exercise.getSets().stream()
                .map(set -> set.getWeightKg() == null ? "-" : set.getWeightKg().stripTrailingZeros().toPlainString())
                .toList();
    }

    @Test
    @DisplayName("«Sostituisci»: i chili dell'ultima volta dell'esercizio nuovo, serie per serie; una serie in più vuota")
    void aReplacedLineTakesTheLoadsOfLastTime() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat con bilanciere", null);
        squat.linkToCatalog(SQUAT, CatalogLinkedBy.CHOICE);
        for (int i = 0; i < 4; i++) {
            squat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 150);
        }
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        String chosen = CANDIDATES.similarTo(SQUAT).get(0).id();
        lastTime(chosen, "60", "65", "70");

        assertThat(service.replace(ATHLETE, plan.getId(), squat.getId(), chosen, "it")).isTrue();

        assertThat(loads(squat)).as("la piramide dell'ultima volta, e la quarta serie che allora non c'era vuota")
                .containsExactly("60", "65", "70", "-");
    }

    @Test
    @DisplayName("«Nuovo esercizio» che prende un nome: le serie vuote sì, quella scritta no")
    void aNewCardThatGetsItsNameTakesTheLoads() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise fresh = plan.addExercise(UUID.randomUUID(), TrainingPlanService.NEW_EXERCISE_NAME, null);
        TrainingPlanSet one = fresh.addSet(UUID.randomUUID(), "8", null, (short) 90);
        TrainingPlanSet two = fresh.addSet(UUID.randomUUID(), "8", null, (short) 90);
        TrainingPlanSet three = fresh.addSet(UUID.randomUUID(), "8", null, (short) 90);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        lastTime(BENCH, "60", "65", "70");

        assertThat(service.saveAll(ATHLETE, plan.getId(), form(fresh, "Panca piana con bilanciere",
                set(one, ""), set(two, "50"), set(three, "")))).isEmpty();

        assertThat(fresh.getCatalogId()).isEqualTo(BENCH);
        assertThat(loads(fresh)).as("i 50 scritti restano").containsExactly("60", "50", "70");
    }

    @Test
    @DisplayName("una rinomina qualunque non riempie: solo «Sostituisci» e il primo nome di «Nuovo esercizio»")
    void anyOtherRenameFillsNothing() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
        TrainingPlanExercise half = plan.addExercise(UUID.randomUUID(), "Squat", null);
        TrainingPlanSet one = half.addSet(UUID.randomUUID(), "8", null, (short) 90);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        lastTime(BENCH, "60");

        assertThat(service.saveAll(ATHLETE, plan.getId(), form(half, "Panca piana con bilanciere", set(one, ""))))
                .isEmpty();

        assertThat(loads(half)).containsExactly("-");
    }

    private static PlanSaveForm.SetRow set(TrainingPlanSet set, String kg) {
        PlanSaveForm.SetRow row = new PlanSaveForm.SetRow();
        row.setId(set.getId());
        row.setReps(set.getReps());
        row.setWeightKg(kg);
        row.setRestSeconds(String.valueOf(set.getRestSeconds()));
        return row;
    }

    private static PlanSaveForm form(TrainingPlanExercise exercise, String name, PlanSaveForm.SetRow... sets) {
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(exercise.getId());
        row.setName(name);
        row.setSets(new ArrayList<>(List.of(sets)));
        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row)));
        return form;
    }
}
