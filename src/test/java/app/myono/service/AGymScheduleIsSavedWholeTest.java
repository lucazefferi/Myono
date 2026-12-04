package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.dto.PlanSaveForm;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.TrainingPlanSet;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>La scheda di palestra salvata è una bozza fino a «Salva modifiche», e «Applica a questa» la riscrive intera, per id</b>
 * (04/12, DA-FARE §120; Luca: <i>«salvando deve chiedere se crearne una nuova con le modifiche o applicare le modifiche a
 * quella»</i>, per <i>«tutte le schede in app, anche schede palestra»</i>).
 *
 * <p>La voce che torna con il suo id tiene l'id, cioè la storia dei carichi; una riga senza id è una voce nuova; quella che il
 * modulo non porta se ne va; l'ordine è quello del modulo. Lo stesso per le serie. Tutto o niente: un carico fuori misura
 * rifiuta e niente è scritto, nemmeno il nome.
 */
class AGymScheduleIsSavedWholeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private TrainingPlanRepository repository;
    private ExerciseHistory history;
    private TrainingPlanService service;
    private TrainingPlan plan;
    private TrainingPlanExercise bench;
    private TrainingPlanExercise squat;
    private TrainingPlanExercise plank;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(TrainingPlanRepository.class);
        history = Mockito.mock(ExerciseHistory.class);
        when(history.lastLoads(Mockito.any(), Mockito.any())).thenReturn(List.of());
        service = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
                Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG,
                CatalogLinks.NO_SWAPS, history,
                Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "Forza A", SportType.STRENGTH);
        bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        bench.addSet(UUID.randomUUID(), "8", new BigDecimal("60"), (short) 90);
        bench.addSet(UUID.randomUUID(), "8", new BigDecimal("62.5"), (short) 90);
        squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);
        plank = plan.addExercise(UUID.randomUUID(), "Plank", null);
        plank.addSet(UUID.randomUUID(), "60\"", null, (short) 60);
        when(repository.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    private static PlanSaveForm.SetRow set(UUID id, String reps, String kg, String rest) {
        PlanSaveForm.SetRow set = new PlanSaveForm.SetRow();
        set.setId(id);
        set.setReps(reps);
        set.setWeightKg(kg);
        set.setRestSeconds(rest);
        return set;
    }

    private static PlanSaveForm.ExerciseRow row(UUID id, String name, PlanSaveForm.SetRow... sets) {
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(id);
        row.setName(name);
        row.setSets(new ArrayList<>(List.of(sets)));
        return row;
    }

    private static PlanSaveForm form(String name, PlanSaveForm.ExerciseRow... rows) {
        PlanSaveForm form = new PlanSaveForm();
        form.setName(name);
        form.setExercises(new ArrayList<>(List.of(rows)));
        return form;
    }

    @Test
    @DisplayName("«Applica a questa»: la scheda intera si riscrive, nell'ordine del modulo, per id")
    void theDraftIsAppliedWhole() {
        UUID firstBenchSet = bench.getSets().get(0).getId();
        UUID stranger = UUID.randomUUID();
        PlanSaveForm draft = form("Forza A bis",
                row(squat.getId(), "Squat", set(squat.getSets().get(0).getId(), "5", "102,5", "120"),
                        set(null, "5", "102,5", "120")),
                row(null, "Stacco", set(null, "3", "140", "180")),
                row(bench.getId(), "Panca piana", set(firstBenchSet, "10", "55", "90")),
                row(bench.getId(), "Panca inclinata", set(null, "10", "40", "90")),
                row(stranger, "Dip", set(stranger, "12", "", "60")));

        assertThat(service.rewriteGym(ATHLETE, PLAN, draft)).isEmpty();
        assertThat(plan.getName()).isEqualTo("Forza A bis");
        List<TrainingPlanExercise> lines = plan.getExercises();
        assertThat(lines).as("cinque righe, cinque voci; il plank, che il modulo non porta, è tolto").hasSize(5)
                .noneMatch(line -> line.getId().equals(plank.getId()));
        assertThat(lines.get(0).getId()).as("lo squat primo, con il suo id").isEqualTo(squat.getId());
        assertThat(lines.get(0).getSets()).hasSize(2).allMatch(one -> new BigDecimal("102.5").compareTo(one.getWeightKg()) == 0);
        assertThat(lines.get(0).getSets().get(0).getId()).as("la serie con il suo id si riscrive")
                .isEqualTo(squat.getSets().get(0).getId());
        assertThat(lines.get(1).getId()).as("una riga senza id è una voce nuova").isNotIn(bench.getId(), squat.getId());
        assertThat(lines.get(1).getName()).isEqualTo("Stacco");
        assertThat(lines.get(2).getId()).as("la panca terza, riscritta").isEqualTo(bench.getId());
        assertThat(lines.get(2).getSets()).as("la serie che il modulo non porta se ne va")
                .extracting(TrainingPlanSet::getId).containsExactly(firstBenchSet);
        assertThat(lines.get(2).getSets().get(0).getReps()).isEqualTo("10");
        assertThat(lines.get(3).getId()).as("lo stesso id una seconda volta è una voce nuova").isNotEqualTo(bench.getId());
        assertThat(lines.get(4).getId()).as("un id che non è della scheda non si trova").isNotEqualTo(stranger);
        assertThat(lines.get(4).getSets().get(0).getId()).isNotEqualTo(stranger);
    }

    @Test
    @DisplayName("«Applica a questa» rifiutato non scrive niente, e un esercizio almeno resta")
    void aRefusedDraftWritesNothing() {
        PlanSaveForm draft = form("Nome nuovo", row(bench.getId(), "Panca piana", set(null, "8", "5000", "90")),
                row(null, "Stacco", set(null, "3", "140", "180")));

        assertThat(service.rewriteGym(ATHLETE, PLAN, draft)).map(TrainingPlanService.Refusal::messageKey)
                .contains("plan.refused.weight");
        assertThat(plan.getName()).isEqualTo("Forza A");
        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getId)
                .containsExactly(bench.getId(), squat.getId(), plank.getId());
        assertThat(bench.getSets()).hasSize(2);

        assertThat(service.rewriteGym(ATHLETE, PLAN, form("Forza A"))).map(TrainingPlanService.Refusal::messageKey)
                .contains("plan.refused.keepOne");
        assertThat(plan.getExercises()).hasSize(3);
        assertThat(service.rewriteGym(UUID.randomUUID(), PLAN, form("Altrui", row(null, "Dip", set(null, "1", "", "")))))
                .as("la scheda di un altro non si trova").isEmpty();
        assertThat(plan.getName()).isEqualTo("Forza A");
        assertThat(plan.getExercises()).hasSize(3);
    }

    /** Come «+ Aggiungi esercizio» della carta di prima: una voce nuova prende i chili dell'ultima volta nelle serie vuote. */
    @Test
    @DisplayName("una voce nuova prende i chili dell'ultima volta nelle serie vuote, una che resta no")
    void aNewLineTakesTheLastLoads() {
        when(history.lastLoads(Mockito.eq(ATHLETE), Mockito.any())).thenReturn(List.of(new BigDecimal("80"),
                new BigDecimal("82.5"), new BigDecimal("85")));
        PlanSaveForm draft = form("Forza A",
                row(bench.getId(), "Panca piana", set(bench.getSets().get(0).getId(), "8", "", "90")),
                row(null, "Stacco", set(null, "5", "", "180"), set(null, "5", "", "180"), set(null, "5", "140", "180")));

        assertThat(service.rewriteGym(ATHLETE, PLAN, draft)).isEmpty();
        assertThat(plan.getExercises().get(1).getSets()).extracting(TrainingPlanSet::getWeightKg)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("80"), new BigDecimal("82.5"), new BigDecimal("140"));
        assertThat(plan.getExercises().get(0).getSets().get(0).getWeightKg()).as("un carico tolto a mano resta tolto").isNull();
    }

    /** «Crea una nuova»: con i limiti di «Applica», perché la creazione un 5000 lo leggerebbe come niente; e questa resta com'era. */
    @Test
    @DisplayName("«Crea una nuova» rifiuta come «Applica», e la scheda aperta resta com'era")
    void aCopyIsRefusedLikeAnApply() {
        PlanSaveForm draft = form("Forza A bis", row(bench.getId(), "Panca piana", set(null, "8", "5000", "90")));
        TrainingPlanService.BlocksCreated refused = service.copyGym(ATHLETE, PLAN, draft);
        assertThat(refused.planId()).isNull();
        assertThat(refused.refusal()).isEqualTo("plan.refused.weight");
        Mockito.verify(repository, Mockito.never()).save(Mockito.any());

        TrainingPlanService.BlocksCreated created = service.copyGym(ATHLETE, PLAN,
                form("Forza A bis", row(bench.getId(), "Panca piana", set(null, "8", "55", "90"))));
        assertThat(created.planId()).isNotNull().isNotEqualTo(PLAN);
        assertThat(plan.getExercises()).hasSize(3);
        assertThat(service.copyGym(UUID.randomUUID(), PLAN, draft)).as("la scheda di un altro non si copia")
                .isEqualTo(new TrainingPlanService.BlocksCreated(null, null));
    }
}
