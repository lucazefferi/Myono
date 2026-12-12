package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;

/**
 * A run or trail card proposed by Myono, or why there is none (12/12). Nothing is saved: it becomes the «Scheda» step of the
 * creation, filled, and the card is born on «Crea».
 *
 * @param name     the card's name, written by Java
 * @param blocks   the blocks, in order; empty with an error
 * @param errorKey the message key to show, or null when it worked
 */
public record RunDraft(String name, List<Block> blocks, String errorKey) {

    /**
     * One block: every repeat the same.
     *
     * @param target     the pace or the zone as the card shows it («5:55/km», «Z2 · 117–137 bpm»)
     * @param recoveryS  the recovery after each repeat, or null
     * @param recovering how the recovery is done ({@link TrainingPlanBlock.Recovery}), or null
     */
    public record Block(TrainingPlanBlock.Kind kind, int repeats, Integer metres, Integer seconds, String target,
            Integer recoveryS, TrainingPlanBlock.Recovery recovering) {
    }

    public RunDraft {
        blocks = blocks == null ? null : Collections.unmodifiableList(new ArrayList<>(blocks));
    }

    public static RunDraft of(String name, List<Block> blocks) {
        return new RunDraft(name, blocks, null);
    }

    public static RunDraft problem(String errorKey) {
        return new RunDraft(null, List.of(), errorKey);
    }

    public boolean failed() {
        return errorKey != null;
    }

    /** The «Scheda» step's form, new each time: the page writes into it. */
    public PlanBlocksForm toForm(SportType sport) {
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName(name);
        form.setSport(sport.id());
        List<PlanBlocksForm.BlockRow> rows = new ArrayList<>();
        for (Block block : blocks) {
            PlanBlocksForm.BlockRow row = PlanBlocksForm.BlockRow.uniform(block.kind(), block.repeats(), block.metres(),
                    block.seconds(), block.target(), block.recoveryS(), null);
            if (block.recovering() != null && block.recoveryS() != null) {
                row.getSets().forEach(set -> set.setRecoveryMode(block.recovering().name()));
            }
            rows.add(row);
        }
        form.setBlocks(rows);
        return form;
    }
}
