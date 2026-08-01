package app.koraei.dto;

import app.koraei.model.AthleteGoal;
import app.koraei.repository.UserGoalRepository.SelectedGoal;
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

    /**
     * Every goal in the vocabulary, ticked or not, in the order the page draws them.
     *
     * <p>The circumferences used to be here too. They live on the profile now, with the height and
     * the weight: the body-fat estimate needs the waist, the neck and sometimes the hip, and three
     * fields split across two pages is how one of them stays empty forever.
     */
    public static GoalsForm of(List<SelectedGoal> selected, BigDecimal targetWeightKg) {
        GoalsForm form = new GoalsForm();
        for (AthleteGoal goal : AthleteGoal.values()) {
            SelectedGoal stored = selected.stream()
                    .filter(row -> row.goal() == goal).findFirst().orElse(null);
            Row row = new Row(goal, stored != null);
            if (stored != null) {
                row.setDetailText(stored.detailText());
                row.setObstacles(stored.obstacles());
                row.setDistanceKm(stored.distanceKm());
            }
            form.goals.add(row);
        }
        form.targetWeightKg = targetWeightKg;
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
        return selectedWithDetails().stream().map(SelectedGoal::goal).toList();
    }

    /** The ticked goals with whatever was typed beside them, which is what gets stored. */
    public List<SelectedGoal> selectedWithDetails() {
        return goals.stream()
                .filter(row -> row != null && row.getGoal() != null && row.isSelected())
                .map(row -> new SelectedGoal(row.getGoal(), clean(row.getDetailText()),
                        row.getObstacles(), row.getDistanceKm()))
                .toList();
    }

    /**
     * Trimmed, cut to the column, and blank becomes nothing.
     *
     * <p>The cut is the point: validation catches an over-long line on the page, but this is the
     * last thing before the database, and a value that slipped past would fail the insert with a
     * constraint error rather than simply being shortened.
     */
    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() <= MAX_DETAIL_LENGTH ? trimmed : trimmed.substring(0, MAX_DETAIL_LENGTH);
    }

    /** Matches {@code user_goals.detail_text}. */
    public static final int MAX_DETAIL_LENGTH = 300;

    /**
     * The same form with every goal in the vocabulary present, keeping what was ticked.
     *
     * <p>Used when a save is refused and the page has to be drawn again: whatever the request
     * contained, the page needs all ten rows in the vocabulary's order, and the athlete needs to see
     * their own ticks still there. Rebuilding from {@link #selected()} gives both.
     */
    public GoalsForm complete() {
        return of(selectedWithDetails(), targetWeightKg);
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





    /** One checkbox, and whatever the goal beside it asked for. Mutable: Spring binds field by field. */
    public static class Row {

        private AthleteGoal goal;
        private boolean selected;
        private String detailText;
        private Integer obstacles;
        private Integer distanceKm;

        public Row() {
        }

        public Row(AthleteGoal goal, boolean selected) {
            this.goal = goal;
            this.selected = selected;
        }

        /** Which extra controls this row draws, if any. Null-safe: Spring can hand us an empty row. */
        public boolean isNeedsText() {
            return goal != null && goal.needsText();
        }

        public boolean isNeedsObstacleCourse() {
            return goal != null && goal.needsObstacleCourse();
        }

        public String getDetailText() {
            return detailText;
        }

        public void setDetailText(String detailText) {
            this.detailText = detailText;
        }

        public Integer getObstacles() {
            return obstacles;
        }

        public void setObstacles(Integer obstacles) {
            this.obstacles = obstacles;
        }

        public Integer getDistanceKm() {
            return distanceKm;
        }

        public void setDistanceKm(Integer distanceKm) {
            this.distanceKm = distanceKm;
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
