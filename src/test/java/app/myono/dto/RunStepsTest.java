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
    @DisplayName("corsa, trail, dal 03/12 Hyrox e dal 04/12 CrossFit e OCR, con almeno una serie e al piu' duecento")
    void onlyRunningAndTrail() {
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.TRAIL))).isPresent();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.HYROX))).isPresent();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.CROSSFIT))).as("dal 04/12").isPresent();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.OCR))).as("dal 04/12").isPresent();
        assertThat(RunSteps.of(UniformBlocks.fourByThousand(ATHLETE, SportType.SWIMMING))).isEmpty();
        assertThat(RunSteps.of(new TrainingPlan(UUID.randomUUID(), ATHLETE, "Vuota", SportType.RUNNING))).isEmpty();
        TrainingPlan long1 = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Lunga", SportType.RUNNING);
        for (int b = 0; b < 5; b++) {
            UniformBlocks.write(long1.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK), TrainingPlanBlock.Kind.WORK,
                    41, 200, null, null, 30, null);
        }
        assertThat(RunSteps.of(long1)).as("205 serie: il tracker").isEmpty();
    }

    /** Un blocco di lavoro con una serie, che nomina un esercizio del catalogo o niente. */
    private static void block(TrainingPlan plan, String catalogId, TrainingPlanBlock.SetPlan set) {
        TrainingPlanBlock block = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        block.update(TrainingPlanBlock.Kind.WORK, set.distanceM() != null ? TrainingPlanBlock.Measure.DISTANCE
                : TrainingPlanBlock.Measure.TIME, null, java.util.List.of(set), UUID::randomUUID);
        block.name(catalogId);
    }

    /**
     * Luca, 04/12: «fai CrossFit e ocr», dopo l'Hyrox dal vivo del 03/12. Un esercizio o un ostacolo si chiude con un tocco e il
     * tempo che cresce (con una durata, verso quella); nel CrossFit un blocco a tempo senza esercizio è la finestra di un
     * AMRAP, senza il GPS; la corsa conta i suoi metri. Fra due blocchi senza recupero non si aspetta START.
     */
    @Test
    @DisplayName("CrossFit e OCR dal vivo: l'esercizio con un tocco, la finestra a tempo senza GPS, la corsa col GPS")
    void aWodRunsLive() {
        TrainingPlan wod = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Murph corto", SportType.CROSSFIT);
        block(wod, null, new TrainingPlanBlock.SetPlan(800, null, "6:00/km", null, null, null, null, null));
        block(wod, "own_thruster", new TrainingPlanBlock.SetPlan(null, null, null, 60, null, null, 21,
                new java.math.BigDecimal("43")));
        block(wod, null, new TrainingPlanBlock.SetPlan(null, 720, "più giri possibile", null, null, null, null, null));
        java.util.List<RunSteps.Step> steps = RunSteps.of(wod).orElseThrow().steps();
        assertThat(steps.get(0).byTap()).as("la corsa del Murph conta i metri").isFalse();
        assertThat(steps.get(0).distanceM()).isEqualTo(800);
        assertThat(steps.get(1).byTap()).as("il thruster si chiude con un tocco").isTrue();
        assertThat(steps.get(1).target()).isEqualTo("21 × 43 kg");
        assertThat(steps.get(1).recoveryS()).as("nel CrossFit il recupero resta").isEqualTo(60);
        assertThat(steps.get(2).byTap()).as("la finestra dell'AMRAP non è una corsa").isTrue();
        assertThat(steps.get(2).durationS()).as("e finisce al suo tempo").isEqualTo(720);
        assertThat(steps.get(2).runs()).isFalse();
        assertThat(steps.get(0).runs()).isTrue();

        TrainingPlan race = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spartan", SportType.OCR);
        block(race, null, new TrainingPlanBlock.SetPlan(null, 300, null, null, null, null, null, null));
        block(race, "own_burpee", new TrainingPlanBlock.SetPlan(null, null, null, null, null, null, 30, null));
        java.util.List<RunSteps.Step> obstacles = RunSteps.of(race).orElseThrow().steps();
        assertThat(obstacles.get(0).byTap()).as("nell'OCR un blocco a tempo senza esercizio è una corsa").isFalse();
        assertThat(obstacles.get(0).runs()).isTrue();
        assertThat(obstacles.get(1).byTap()).isTrue();
        assertThat(RunSteps.CONTINUOUS).containsExactlyInAnyOrder(SportType.HYROX, SportType.CROSSFIT, SportType.OCR);
    }

    /** Un blocco con il suo segno del tempo (V273). */
    private static void timed(TrainingPlan plan, String catalogId, TrainingPlanBlock.Timing timing, Integer metres,
            Integer seconds) {
        TrainingPlanBlock block = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        block.update(TrainingPlanBlock.Kind.WORK, metres != null ? TrainingPlanBlock.Measure.DISTANCE
                : TrainingPlanBlock.Measure.TIME, null,
                java.util.List.of(new TrainingPlanBlock.SetPlan(metres, seconds, null, null)), UUID::randomUUID);
        block.name(catalogId);
        block.time(timing);
    }

    /**
     * Luca, 04/12: «Fai 40 lotto 4». La finestra di un AMRAP è a tocco e porta i giri; i blocchi dopo, fino a un blocco con
     * un suo segno o di un altro tipo, sono il giro (anche una corsa: l'AMRAP dell'Hyrox ha i 300 m dentro); un EMOM è il suo
     * minuto. Senza il segno niente cambia, e l'impronta delle schede di prima resta quella.
     */
    @Test
    @DisplayName("AMRAP ed EMOM: la finestra, il giro dopo di lei, il minuto; senza segno nessun ruolo e la stessa impronta")
    void theRolesOfAWod() {
        TrainingPlan hyrox = new TrainingPlan(UUID.randomUUID(), ATHLETE, "AMRAP 15", SportType.HYROX);
        timed(hyrox, null, TrainingPlanBlock.Timing.AMRAP, null, 900);
        timed(hyrox, null, null, 300, null);
        timed(hyrox, "own_burpee", null, null, null);
        timed(hyrox, "own_burpee", TrainingPlanBlock.Timing.EMOM, null, 60);
        timed(hyrox, "own_burpee", null, null, null);
        java.util.List<RunSteps.Step> steps = RunSteps.of(hyrox).orElseThrow().steps();
        assertThat(steps).extracting(RunSteps.Step::role).containsExactly(RunSteps.Role.AMRAP, RunSteps.Role.ROUND,
                RunSteps.Role.ROUND, RunSteps.Role.EMOM, RunSteps.Role.NONE);
        assertThat(steps.get(0).byTap()).as("la finestra dell'Hyrox non è una corsa a tempo").isTrue();
        assertThat(steps.get(0).runs()).isFalse();

        TrainingPlanBlock wrong = hyrox.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        wrong.update(TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Measure.DISTANCE, null,
                java.util.List.of(new TrainingPlanBlock.SetPlan(400, null, null, null)), UUID::randomUUID);
        wrong.time(TrainingPlanBlock.Timing.AMRAP);
        assertThat(wrong.getTiming()).as("un AMRAP a metri non si scrive").isNull();

        TrainingPlan plain = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Senza", SportType.HYROX);
        timed(plain, null, null, null, 900);
        timed(plain, "own_burpee", null, null, null);
        RunSteps before = RunSteps.of(plain).orElseThrow();
        assertThat(before.steps()).extracting(RunSteps.Step::role).containsOnly(RunSteps.Role.NONE);
        TrainingPlan same = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Senza", SportType.HYROX);
        timed(same, null, TrainingPlanBlock.Timing.AMRAP, null, 900);
        timed(same, "own_burpee", null, null, null);
        assertThat(RunSteps.of(same).orElseThrow().print()).as("il segno sposta i numeri: cambia l'impronta")
                .isNotEqualTo(before.print());
    }
}
