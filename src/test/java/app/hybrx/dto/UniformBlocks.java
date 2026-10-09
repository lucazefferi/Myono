package app.hybrx.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import app.hybrx.model.HyroxStation;
import app.hybrx.model.TrainingPlanBlock;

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

    /** Scrive un blocco uguale su un blocco di una scheda. */
    public static void write(TrainingPlanBlock block, TrainingPlanBlock.Kind kind, int repeats, Integer distanceM,
            Integer durationS, String target, Integer recoveryS, HyroxStation station) {
        block.update(kind, distanceM == null && durationS != null ? TrainingPlanBlock.Measure.TIME
                : TrainingPlanBlock.Measure.DISTANCE, station, sets(repeats, distanceM, durationS, target, recoveryS),
                UUID::randomUUID);
    }
}
