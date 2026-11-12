package app.myono.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;

/**
 * Un blocco tutto uguale per le prove, scritto come prima delle serie (V157): «6 × 1000 m a 4:30/km, recupero 1:30» sono
 * sei serie uguali, con il recupero su tutte tranne l'ultima - la regola della migrazione e di
 * {@link PlanBlocksForm.BlockRow#uniform}. Le prove dei blocchi sono nate cosi', e dicono ancora un blocco cosi'.
 */
public final class UniformBlocks {

    private UniformBlocks() {
    }

    /** Le serie di un blocco uguale. */
    public static List<TrainingPlanBlock.SetPlan> sets(int repeats, Integer distanceM, Integer durationS, String target,
            Integer recoveryS) {
        List<TrainingPlanBlock.SetPlan> sets = new ArrayList<>();
        int count = Math.max(1, repeats);
        for (int n = 1; n <= count; n++) {
            sets.add(new TrainingPlanBlock.SetPlan(distanceM, durationS, target,
                    n < count || count == 1 ? recoveryS : null));
        }
        return sets;
    }

    /** La vista di un blocco uguale, come la scheda la legge. */
    public static PlanBlockView view(UUID id, TrainingPlanBlock.Kind kind, int repeats, Integer distanceM,
            Integer durationS, String target, Integer recoveryS, HyroxStation station) {
        return new PlanBlockView(id, kind, distanceM == null && durationS != null ? TrainingPlanBlock.Measure.TIME
                : TrainingPlanBlock.Measure.DISTANCE, station, sets(repeats, distanceM, durationS, target, recoveryS)
                        .stream().map(set -> new PlanBlockView.SetView(set.distanceM(), set.durationS(), set.target(),
                                set.recoveryS())).toList());
    }

    /** Il modo del recupero su ogni serie del blocco che ne ha uno (V179: il modo e' della serie). */
    public static void recoverBy(TrainingPlanBlock block, TrainingPlanBlock.Recovery mode) {
        block.update(block.getKind(), block.getMeasure(), block.getStation(), block.getSets().stream()
                .map(app.myono.model.TrainingPlanBlockSet::plan)
                .map(set -> new TrainingPlanBlock.SetPlan(set.distanceM(), set.durationS(), set.target(), set.recoveryS(),
                        set.recoveryM(), set.recovers() ? mode : null))
                .toList(), UUID::randomUUID);
    }

    /** Scrive un blocco uguale su un blocco di una scheda. */
    public static void write(TrainingPlanBlock block, TrainingPlanBlock.Kind kind, int repeats, Integer distanceM,
            Integer durationS, String target, Integer recoveryS, HyroxStation station) {
        block.update(kind, distanceM == null && durationS != null ? TrainingPlanBlock.Measure.TIME
                : TrainingPlanBlock.Measure.DISTANCE, station, sets(repeats, distanceM, durationS, target, recoveryS),
                UUID::randomUUID);
    }

    /**
     * La seduta del mock 2 delle ripetute dal vivo (lotto 2): riscaldamento 2 km, 4 × 1000 m a 4:38/km con 90 secondi di
     * recupero (l'ultima senza), defaticamento 2 km: sei serie.
     */
    public static TrainingPlan fourByThousand(UUID userId, SportType sport) {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), userId, "4 × 1.000 m", sport);
        write(plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WARMUP), TrainingPlanBlock.Kind.WARMUP, 1, 2000,
                null, "6:00/km", null, null);
        write(plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK), TrainingPlanBlock.Kind.WORK, 4, 1000, null,
                "4:38/km", 90, null);
        write(plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.COOLDOWN), TrainingPlanBlock.Kind.COOLDOWN, 1, 2000,
                null, null, null, null);
        return plan;
    }
}
