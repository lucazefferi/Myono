package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;

/**
 * A card of another sport proposed by Myono, or why there is none (12/12). Nothing is saved: it becomes the «Scheda» step of
 * the creation, filled, and the card is born on «Salva la scheda».
 *
 * @param sportName the sport as the athlete wrote it
 * @param name      the card's name, written by Java («MMA · 60′»)
 * @param why       one line from the coach on why this session
 * @param blocks    the blocks, in order; empty with an error
 * @param ours      the sport of ours the coach read the name as, or null: then the page opens that sport's creation
 * @param errorKey  the message key to show, or null when it worked
 */
public record SportCardDraft(String sportName, String name, String why, List<Block> blocks, SportType ours,
        String errorKey) {

    /**
     * One block, in words: its title and how it is done, with its repeats, its length and its rest.
     *
     * @param recoveryS the rest after each repeat, or null
     */
    public record Block(TrainingPlanBlock.Kind kind, String title, String how, int repeats, Integer metres,
            Integer seconds, Integer recoveryS) {
    }

    public SportCardDraft {
        blocks = blocks == null ? null : Collections.unmodifiableList(new ArrayList<>(blocks));
    }

    public static SportCardDraft of(String sportName, String name, String why, List<Block> blocks) {
        return new SportCardDraft(sportName, name, why, blocks, null, null);
    }

    /** The coach read the name as one of our sports. */
    public static SportCardDraft oursIs(String sportName, SportType ours) {
        return new SportCardDraft(sportName, null, null, List.of(), ours, null);
    }

    public static SportCardDraft problem(String errorKey) {
        return new SportCardDraft(null, null, null, List.of(), null, errorKey);
    }

    public boolean failed() {
        return errorKey != null;
    }

    /** The «Scheda» step's form, new each time: the page writes into it. */
    public PlanBlocksForm toForm() {
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName(name);
        form.setSport(SportType.OTHER.id());
        form.setSportName(sportName);
        List<PlanBlocksForm.BlockRow> rows = new ArrayList<>();
        for (Block block : blocks) {
            rows.add(PlanBlocksForm.BlockRow.uniform(block.kind(), block.repeats(), block.metres(), block.seconds(),
                    null, block.repeats() > 1 ? block.recoveryS() : null, null).told(block.title(), block.how()));
        }
        form.setBlocks(rows);
        return form;
    }
}
