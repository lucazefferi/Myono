package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.dto.BlockFields;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.RunSteps;
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Una stazione di Hyrox si conta a ripetizioni e si carica a chili</b> (V272, 03/12; Luca su una scheda di Hyrox scritta da
 * Myono: «tratta ogni blocco come corsa quindi [...] c'è sempre distanza rec ecc, non imposta da solo rep kg e recupero»).
 *
 * <p>Le regole che questa prova tiene: le ripetute e i chili si leggono dai loro campi, con la virgola, e un valore che non si
 * legge rifiuta il salvataggio intero con il blocco e la serie; si tengono solo dove il blocco li prende - una stazione con
 * un carico o un esercizio -, non sulla corsa né sugli ergometri; e dal vivo una stazione finisce con un tocco, con quello che
 * chiede scritto in una riga.
 */
class AHyroxBlockCountsRepsAndKilosTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final ExerciseCatalog EXERCISES = new ExerciseCatalog(app.myono.TestJson.mapper());

    private TrainingPlanService service;
    private TrainingPlan plan;
    private TrainingPlanBlock block;

    @BeforeEach
    void setUp() {
        TrainingPlanRepository repository = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
                Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(EXERCISES),
                CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "Hyrox", SportType.HYROX);
        block = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    private PlanBlocksForm form(String station, String amount, String reps, String kg) {
        PlanBlocksForm.SetRow set = new PlanBlocksForm.SetRow();
        set.setAmount(amount);
        set.setReps(reps);
        set.setKg(kg);
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setId(block.getId());
        row.setKind("WORK");
        row.setStation(station);
        row.setSets(new java.util.ArrayList<>(List.of(set)));
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName("Hyrox");
        form.setBlocks(new java.util.ArrayList<>(List.of(row)));
        return form;
    }

    @Test
    @DisplayName("i wall ball si salvano con le ripetute e i chili, la slitta con i metri e i chili, con la virgola")
    void aStationKeepsItsRepsAndKilos() {
        assertThat(service.saveBlocks(ATHLETE, PLAN, form("WALL_BALLS", null, "50", "6"), null)).isEmpty();
        TrainingPlanBlock.SetPlan wallBalls = block.getSets().get(0).plan();
        assertThat(wallBalls.reps()).isEqualTo(50);
        assertThat(wallBalls.weightKg()).isEqualByComparingTo("6");

        assertThat(service.saveBlocks(ATHLETE, PLAN, form("SLED_PUSH", "25", null, "152,5"), null)).isEmpty();
        TrainingPlanBlock.SetPlan sled = block.getSets().get(0).plan();
        assertThat(sled.distanceM()).isEqualTo(25);
        assertThat(sled.reps()).isNull();
        assertThat(sled.weightKg()).isEqualByComparingTo("152.5");
    }

    @Test
    @DisplayName("sulla corsa e su uno SkiErg le caselle nascoste non lasciano niente")
    void aRunOrAnErgometerTakesNoLoad() {
        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, "1000", "50", "6"), null)).isEmpty();
        assertThat(block.getSets().get(0).plan().reps()).isNull();
        assertThat(block.getSets().get(0).plan().weightKg()).isNull();
        assertThat(service.saveBlocks(ATHLETE, PLAN, form("SKI_ERG", "500", "10", "20"), null)).isEmpty();
        assertThat(block.getSets().get(0).plan().reps()).isNull();
        assertThat(block.getSets().get(0).plan().weightKg()).isNull();
        assertThat(HyroxStation.ROWING.takesLoad()).isFalse();
        assertThat(HyroxStation.FARMERS_CARRY.takesLoad()).isTrue();
    }

    @Test
    @DisplayName("un numero che non si legge rifiuta il salvataggio, e non scrive niente")
    void anUnreadableNumberRefuses() {
        assertThat(service.saveBlocks(ATHLETE, PLAN, form("WALL_BALLS", null, "50", "6"), null)).isEmpty();
        assertThat(service.saveBlocks(ATHLETE, PLAN, form("WALL_BALLS", null, "cinquanta", "6"), null))
                .contains("plan.blocks.error.reps");
        assertThat(service.saveBlocks(ATHLETE, PLAN, form("WALL_BALLS", null, "50", "sei"), null))
                .contains("plan.blocks.error.kilos");
        assertThat(block.getSets().get(0).plan().reps()).as("il rifiuto lascia la serie com'era").isEqualTo(50);
    }

    @Test
    @DisplayName("le ripetute e i chili come si scrivono e come si leggono")
    void theShapes() {
        assertThat(BlockFields.reps("50")).isEqualTo(50);
        assertThat(BlockFields.reps("50 rip")).isEqualTo(50);
        assertThat(BlockFields.reps(" ")).isNull();
        assertThat(BlockFields.kilos("22,5 kg")).isEqualByComparingTo("22.5");
        assertThat(BlockFields.load(50, new BigDecimal("6.00"))).isEqualTo("50 × 6 kg");
        assertThat(BlockFields.load(20, null)).isEqualTo("20 rip.");
        assertThat(BlockFields.load(null, new BigDecimal("22.5"))).isEqualTo("22,5 kg");
        assertThat(BlockFields.load(null, null)).isNull();
    }

    @Test
    @DisplayName("dal vivo una stazione finisce con un tocco e dice in una riga cosa chiede; la corsa conta i suoi metri")
    void liveAStationEndsByTap() {
        assertThat(service.saveBlocks(ATHLETE, PLAN, form("SLED_PUSH", "25", null, "101"), null)).isEmpty();
        TrainingPlanBlock run = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        run.update(TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Measure.DISTANCE, null,
                List.of(new TrainingPlanBlock.SetPlan(1000, null, "5:00/km", null)), UUID::randomUUID);
        RunSteps steps = RunSteps.of(plan).orElseThrow();
        RunSteps.Step sled = steps.steps().get(0);
        assertThat(sled.byTap()).isTrue();
        assertThat(sled.distanceM()).as("i metri della slitta non li conta il GPS").isNull();
        assertThat(sled.target()).isEqualTo("25 m · 101 kg");
        assertThat(sled.station()).isEqualTo(HyroxStation.SLED_PUSH);
        RunSteps.Step running = steps.steps().get(1);
        assertThat(running.byTap()).isFalse();
        assertThat(running.distanceM()).isEqualTo(1000);
        assertThat(RunSteps.CONTINUOUS).containsExactly(SportType.HYROX);
    }
}
