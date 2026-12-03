package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;

/**
 * I passi delle ripetute dal vivo (lotto 2, 12/10): ogni serie in ordine, le ripetute numerate, e un'impronta che cambia
 * quando cambia quello che decide dove va un numero.
 */
class RunStepsTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("una serie per passo, in ordine, con le ripetute numerate e il recupero della serie")
    void everySetIsAStep() {
        RunSteps steps = RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.RUNNING)).orElseThrow();
        assertThat(steps.steps()).hasSize(6);
        assertThat(steps.steps()).extracting(RunSteps.Step::kind).containsExactly(TrainingPlanBlock.Kind.WARMUP,
                TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Kind.WORK,
                TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Kind.COOLDOWN);
        assertThat(steps.steps()).extracting(RunSteps.Step::work).containsExactly(0, 1, 2, 3, 4, 0);
        assertThat(steps.steps()).extracting(RunSteps.Step::recoveryS).containsExactly(null, 90, 90, 90, null, null);
        assertThat(steps.steps().get(1).target()).isEqualTo("4:38/km");
        assertThat(steps.steps().get(2)).extracting(RunSteps.Step::block, RunSteps.Step::set, RunSteps.Step::sets)
                .containsExactly(2, 2, 4);
        assertThat(steps.workCount()).isEqualTo(4);
        assertThat(steps.print()).matches("[0-9a-f]{16}");
    }

    @Test
    @DisplayName("ogni serie porta come si recupera dopo di lei (V165, della serie dalla V179), e l'impronta non cambia")
    void theRecoveryModeTravels() {
        TrainingPlan plan = UniformBlocks.fourByThousand(ATHLETE, SportType.RUNNING);
        String before = RunSteps.of(plan).orElseThrow().print();
        UniformBlocks.recoverBy(plan.getBlocks().get(1), TrainingPlanBlock.Recovery.JOGGING);
        RunSteps steps = RunSteps.of(plan).orElseThrow();
        assertThat(steps.steps()).extracting(RunSteps.Step::recovery).containsExactly(null,
                TrainingPlanBlock.Recovery.JOGGING, TrainingPlanBlock.Recovery.JOGGING, TrainingPlanBlock.Recovery.JOGGING,
                null, null);
        assertThat(steps.print()).as("non sposta dove va un numero").isEqualTo(before);
    }

    /**
     * Luca, 26/10: <i>«Il recupero mettilo in una riga a parte del blocco, così si può scegliere se a secondi o a distanza
     * come per le attività»</i>. I metri del recupero arrivano al passo, e cambiano l'impronta: decidono quando finisce.
     */
    @Test
    @DisplayName("un recupero a distanza arriva al passo con i suoi metri, e l'impronta cambia")
    void aRecoveryByDistanceTravels() {
        TrainingPlan plan = UniformBlocks.fourByThousand(ATHLETE, SportType.RUNNING);
        String before = RunSteps.of(plan).orElseThrow().print();
        TrainingPlanBlock work = plan.getBlocks().get(1);
        work.update(work.getKind(), work.getMeasure(), null, java.util.List.of(
                new TrainingPlanBlock.SetPlan(1000, null, "4:38/km", null, 200, TrainingPlanBlock.Recovery.JOGGING),
                new TrainingPlanBlock.SetPlan(1000, null, "4:38/km", null, 200, TrainingPlanBlock.Recovery.JOGGING),
                new TrainingPlanBlock.SetPlan(1000, null, "4:38/km", null, 200, TrainingPlanBlock.Recovery.JOGGING),
                new TrainingPlanBlock.SetPlan(1000, null, "4:38/km", null, null, null)), UUID::randomUUID);
        RunSteps steps = RunSteps.of(plan).orElseThrow();
        assertThat(steps.steps()).extracting(RunSteps.Step::recoveryM).containsExactly(null, 200, 200, 200, null, null);
        assertThat(steps.steps()).extracting(RunSteps.Step::recoveryS).containsOnlyNulls();
        assertThat(steps.steps().get(1).recovers()).isTrue();
        assertThat(steps.print()).as("i metri decidono quando finisce il recupero").isNotEqualTo(before);
    }

    @Test
    @DisplayName("l'impronta cambia con la misura o il recupero, non con il passo scritto")
    void thePrintFollowsWhatMoves() {
        TrainingPlan plan = UniformBlocks.fourByThousand(ATHLETE, SportType.RUNNING);
        String before = RunSteps.of(plan).orElseThrow().print();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.TRAIL)).orElseThrow().print())
                .as("lo stesso piano, la stessa impronta").isEqualTo(before);
        TrainingPlanBlock work = plan.getBlocks().get(1);
        UniformBlocks.write(work, TrainingPlanBlock.Kind.WORK, 4, 1000, null, "4:20/km", 90, null);
        assertThat(RunSteps.of(plan).orElseThrow().print()).as("il passo scritto non sposta niente").isEqualTo(before);
        UniformBlocks.write(work, TrainingPlanBlock.Kind.WORK, 4, 1000, null, "4:20/km", 60, null);
        assertThat(RunSteps.of(plan).orElseThrow().print()).isNotEqualTo(before);
        UniformBlocks.write(work, TrainingPlanBlock.Kind.WORK, 5, 1000, null, "4:20/km", 90, null);
        assertThat(RunSteps.of(plan).orElseThrow().print()).isNotEqualTo(before);
    }

    @Test
    @DisplayName("corsa, trail e dal 03/12 Hyrox, con almeno una serie e al piu' duecento")
    void onlyRunningAndTrail() {
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.TRAIL))).isPresent();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.HYROX))).isPresent();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.CROSSFIT))).isEmpty();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.SWIMMING))).isEmpty();
        assertThat(RunSteps.of(new TrainingPlan(UUID.randomUUID(), ATHLETE, "Vuota", SportType.RUNNING))).isEmpty();
        TrainingPlan long1 = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Lunga", SportType.RUNNING);
        for (int b = 0; b < 5; b++) {
            UniformBlocks.write(long1.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK), TrainingPlanBlock.Kind.WORK,
                    41, 200, null, null, 30, null);
        }
        assertThat(RunSteps.of(long1)).as("205 serie: il tracker").isEmpty();
    }
}
