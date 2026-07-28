package app.koraei.dto;

import app.koraei.model.AthleteGoal;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The goals page, as it arrives back from the browser.
 *
 * <p>One row per goal in the vocabulary rather than a list of the ticked ones, because a checkbox
 * that is unticked sends nothing at all: without a row for every goal there is no way to tell "the
 * athlete cleared this" from "the athlete never saw it". Same shape, and the same reason, as
 * {@link ProfileForm}'s disciplines.
 *
 * <p>The measurements sit here too. They belong to the same page and the same save, and splitting
 * them into a second form would mean two submits for one intention.
 */
public class GoalsForm {

    private List<Row> goals = new ArrayList<>();

    /** The weight they are aiming for. Validated by {@code WeightGuardrail}, not by an annotation. */
    private BigDecimal targetWeightKg;

    /** Optional, and kept as a measurement — no body-fat percentage is derived from it. */
    private BigDecimal waistCm;

    private BigDecimal wristCm;

    /** Every goal in the vocabulary, ticked or not, in the order the page draws them. */
    public static GoalsForm of(List<AthleteGoal> selected, BigDecimal targetWeightKg,
            BigDecimal waistCm, BigDecimal wristCm) {
        GoalsForm form = new GoalsForm();
        for (AthleteGoal goal : AthleteGoal.values()) {
            form.goals.add(new Row(goal, selected.contains(goal)));
        }
        form.targetWeightKg = targetWeightKg;
        form.waistCm = waistCm;
        form.wristCm = wristCm;
        return form;
    }

    /**
     * Only the ticked ones, which is what gets stored.
     *
     * <p>Skips rows with no goal in them. Spring grows this list to fit whatever indices the request
     * happens to contain, so a form posting only {@code goals[8]} arrives with eight empty rows in
     * front of it — a stale page, or somebody editing the request by hand. Ignoring an empty row is
     * right; a null pointer while re-rendering is not, and that is what this used to do.
     */
    public List<AthleteGoal> selected() {
        return goals.stream()
                .filter(row -> row != null && row.getGoal() != null && row.isSelected())
                .map(Row::getGoal)
                .toList();
    }

    /**
     * The same form with every goal in the vocabulary present, keeping what was ticked.
     *
     * <p>Used when a save is refused and the page has to be drawn again: whatever the request
     * contained, the page needs all ten rows in the vocabulary's order, and the athlete needs to see
     * their own ticks still there. Rebuilding from {@link #selected()} gives both.
     */
    public GoalsForm complete() {
        return of(selected(), targetWeightKg, waistCm, wristCm);
    }

    /** Whether a target weight is worth keeping: only when the goal that needs one is ticked. */
    public boolean wantsWeightTarget() {
        return selected().stream().anyMatch(AthleteGoal::needsTargetWeight);
    }

    public List<Row> getGoals() {
        return goals;
    }

    public void setGoals(List<Row> goals) {
        this.goals = goals;
    }

    public BigDecimal getTargetWeightKg() {
        return targetWeightKg;
    }

    public void setTargetWeightKg(BigDecimal targetWeightKg) {
        this.targetWeightKg = targetWeightKg;
    }

    public BigDecimal getWaistCm() {
        return waistCm;
    }

    public void setWaistCm(BigDecimal waistCm) {
        this.waistCm = waistCm;
    }

    public BigDecimal getWristCm() {
        return wristCm;
    }

    public void setWristCm(BigDecimal wristCm) {
        this.wristCm = wristCm;
    }

    /** One checkbox. Mutable because Spring binds into it field by field. */
    public static class Row {

        private AthleteGoal goal;
        private boolean selected;

        public Row() {
        }

        public Row(AthleteGoal goal, boolean selected) {
            this.goal = goal;
            this.selected = selected;
        }

        /**
         * Groups the checkboxes on the page without the template holding its own list.
         *
         * <p>Null-safe, and not defensively for its own sake: Spring fills this list to reach
         * whatever index a request names, so a row can genuinely arrive with no goal in it, and the
         * template reads this getter for every row it draws. An empty row belongs to no category and
         * is drawn by nothing.
         */
        public String getCategory() {
            return goal == null ? "" : goal.category().messageSuffix();
        }

        public String getMessageSuffix() {
            return goal == null ? "" : goal.messageSuffix();
        }

        public boolean isNeedsTargetWeight() {
            return goal != null && goal.needsTargetWeight();
        }

        public AthleteGoal getGoal() {
            return goal;
        }

        public void setGoal(AthleteGoal goal) {
            this.goal = goal;
        }

        public boolean isSelected() {
            return selected;
        }

        public void setSelected(boolean selected) {
            this.selected = selected;
        }
    }
}
