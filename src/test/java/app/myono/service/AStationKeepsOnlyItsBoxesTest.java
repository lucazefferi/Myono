package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.dto.PlanBlocksForm;
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Una stazione ha le sue caselle, e l'Hyrox non ha recupero</b> (03/12, Luca sulla carta dei wall ball: «Recupero non c'è
 * nell'Hyrox e ocr porco zio, inoltre va sempre a tempo in CrossFit, cosa sono quei box vuoti?»).
 *
 * <p>Le regole che questa prova tiene, dal lato del server - la pagina nasconde le stesse caselle, ma un campo nascosto parte
 * lo stesso: i wall ball hanno ripetizioni e chili, le slitte metri e chili, i burpee i metri, gli ergometri metri e passo; un
 * numero in una casella che la stazione non ha non resta scritto; nell'Hyrox e nell'OCR un recupero mandato non si scrive; nel
 * CrossFit si legge sempre in secondi, anche se arriva «a distanza».
 */
class AStationKeepsOnlyItsBoxesTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ExerciseCatalog EXERCISES = new ExerciseCatalog(app.myono.TestJson.mapper());

    private final TrainingPlanRepository repository = Mockito.mock(TrainingPlanRepository.class);
    private final TrainingPlanService service = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
            Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(EXERCISES),
            CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY, Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));

    private TrainingPlanBlock saved(SportType sport, String station, String recoveryMeasure, String amount, String reps,
            String kg, String recovery) {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Scheda", sport);
        TrainingPlanBlock block = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        PlanBlocksForm.SetRow set = new PlanBlocksForm.SetRow();
        set.setAmount(amount);
        set.setReps(reps);
        set.setKg(kg);
        set.setRecovery(recovery);
        set.setRecoveryMode("WALKING");
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setId(block.getId());
        row.setKind("WORK");
        row.setStation(station);
        row.setRecoveryMeasure(recoveryMeasure);
        row.setSets(new java.util.ArrayList<>(List.of(set)));
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName("Scheda");
        form.setBlocks(new java.util.ArrayList<>(List.of(row)));
        assertThat(service.saveBlocks(ATHLETE, plan.getId(), form, null)).isEmpty();
        return block;
    }

    @Test
    @DisplayName("ogni stazione tiene solo i suoi numeri: i wall ball senza metri, la slitta senza ripetizioni, i burpee i metri")
    void eachStationKeepsItsNumbers() {
        TrainingPlanBlock.SetPlan wallBalls = saved(SportType.HYROX, "WALL_BALLS", null, "100", "50", "6", null)
                .getSets().get(0).plan();
        assertThat(wallBalls.distanceM()).as("i wall ball non hanno metri").isNull();
        assertThat(wallBalls.reps()).isEqualTo(50);
        assertThat(wallBalls.weightKg()).isEqualByComparingTo("6");

        TrainingPlanBlock.SetPlan sled = saved(SportType.HYROX, "SLED_PUSH", null, "25", "12", "152", null)
                .getSets().get(0).plan();
        assertThat(sled.distanceM()).isEqualTo(25);
        assertThat(sled.reps()).as("la slitta non si conta a ripetizioni").isNull();
        assertThat(sled.weightKg()).isEqualByComparingTo("152");

        TrainingPlanBlock.SetPlan burpees = saved(SportType.HYROX, "BURPEE_BROAD_JUMP", null, "80", "20", "10", null)
                .getSets().get(0).plan();
        assertThat(burpees.distanceM()).isEqualTo(80);
        assertThat(burpees.reps()).isNull();
        assertThat(burpees.weightKg()).as("i burpee non hanno un carico").isNull();
    }

    @Test
    @DisplayName("nell'Hyrox e nell'OCR un recupero mandato non si scrive; nel CrossFit si legge in secondi")
    void theRecoveryByTheSport() {
        TrainingPlanBlock.SetPlan hyrox = saved(SportType.HYROX, null, "DISTANCE", "1000", null, null, "200")
                .getSets().get(0).plan();
        assertThat(hyrox.recoveryS()).isNull();
        assertThat(hyrox.recoveryM()).isNull();
        assertThat(hyrox.recoveryMode()).isNull();
        assertThat(hyrox.distanceM()).as("la corsa resta").isEqualTo(1000);

        TrainingPlanBlock.SetPlan ocr = saved(SportType.OCR, null, null, "1000", null, null, "1:30").getSets().get(0)
                .plan();
        assertThat(ocr.recoveryS()).isNull();

        TrainingPlanBlock crossfit = saved(SportType.CROSSFIT, null, "DISTANCE", "400", null, null, "90");
        assertThat(crossfit.getRecoveryMeasure()).isEqualTo(TrainingPlanBlock.Measure.TIME);
        assertThat(crossfit.getSets().get(0).plan().recoveryS()).as("90 secondi, non 90 metri").isEqualTo(90);
        assertThat(crossfit.getSets().get(0).plan().recoveryM()).isNull();

        TrainingPlanBlock.SetPlan running = saved(SportType.RUNNING, null, "DISTANCE", "1000", null, null, "200")
                .getSets().get(0).plan();
        assertThat(running.recoveryM()).as("la corsa sceglie ancora").isEqualTo(200);
    }

    @Test
    @DisplayName("le caselle che una stazione non ha, come classi per la pagina, e l'esercizio del catalogo che è")
    void theMissingBoxes() {
        assertThat(PlanBlocksForm.BlockRow.missingFieldsOf(HyroxStation.WALL_BALLS))
                .isEqualTo("has-station single-row no-amount no-pace");
        assertThat(PlanBlocksForm.BlockRow.missingFieldsOf(HyroxStation.SLED_PUSH)).isEqualTo("has-station single-row no-pace no-reps");
        assertThat(PlanBlocksForm.BlockRow.missingFieldsOf(HyroxStation.SKI_ERG)).isEqualTo("has-station no-reps no-kg");
        assertThat(PlanBlocksForm.BlockRow.missingFieldsOf(null)).isEmpty();
        // Un esercizio del catalogo (CrossFit, OCR; 03/12, «Ovviamente tutto anche per CrossFit e ocr»): niente passo, i
        // numeri sulla riga, i metri o il tempo accanto solo se il blocco li dice.
        PlanBlocksForm.BlockRow thruster = PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 3, null, null, null,
                null, null).naming("Thruster con bilanciere").loaded(21, java.math.BigDecimal.valueOf(43));
        assertThat(thruster.missingFields()).isEqualTo("has-exercise single-row no-pace no-amount");
        PlanBlocksForm.BlockRow row = PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 1, 500, null, null, null,
                null).naming("Vogatore");
        assertThat(row.missingFields()).as("una remata dice i metri, e nient'altro").isEqualTo(
                "has-exercise single-row no-pace no-reps no-kg");
        assertThat(PlanBlocksForm.BlockRow.exerciseFields(false, false, false)).as("un esercizio appena scritto")
                .isEqualTo("has-exercise single-row no-pace no-amount");
        PlanBlocksForm.BlockRow emom = PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 10, null, 60, null, null,
                null).naming("Kettlebell swing").loaded(15, java.math.BigDecimal.valueOf(24));
        assertThat(emom.missingFields()).isEqualTo("has-exercise single-row no-pace three-numbers");
        assertThat(PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 1, 400, null, "2:00", null, null)
                .missingFields()).as("una corsa del WOD resta com'è").isEmpty();
        assertThat(SportType.OCR.namesAnExercise()).as("l'OCR nomina un esercizio, dal 03/12").isTrue();
        // «Nascondi blocchi di corsa» (04/12): una corsa è un blocco senza stazione né esercizio, a metri o a tempo («I blocchi
        // di corsa possono essere anche a tempo non solo in metri»).
        assertThat(PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 1, 1000, null, null, null, null).runs()).isTrue();
        assertThat(PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 1, null, 300, null, null, null).runs())
                .as("cinque minuti di corsa").isTrue();
        assertThat(PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 1, 25, null, null, null, "SLED_PUSH").runs())
                .isFalse();
        assertThat(thruster.runs()).as("un esercizio non è una corsa").isFalse();
        for (HyroxStation station : HyroxStation.values()) {
            assertThat(WorkoutCatalog.stationOf(station.exerciseId())).as("la strada inversa").isEqualTo(station);
            assertThat(EXERCISES.withPhotos(station.exerciseId())).as("%s ha la sua immagine", station).isNotNull();
        }
    }
}
