package app.koraei.model;

import java.util.Arrays;
import java.util.List;

/**
 * What the athlete is training for.
 *
 * <p>A closed set, for the same reason {@link SportType} and {@link SupportedLanguage} are: the
 * value arrives from a form, and validating against a fixed vocabulary means an unexpected one can
 * only be ignored, never stored and never reflected back.
 *
 * <p>Separate from {@code SportType}. A discipline is what an athlete *does* — running, weights —
 * and drives which figures the dashboard can compute. A goal is what they are doing it *for*, and
 * two people who both tick "running" want different things from the coach if one is training for a
 * marathon and the other runs to clear their head. The distinction is what makes both worth asking.
 *
 * <p>The {@link Category} is not decoration: it groups the checkboxes on the page, and it is how the
 * dashboard decides which sections an athlete has any use for.
 */
public enum AthleteGoal {

    RUN_5K(Category.RUNNING),
    RUN_10K(Category.RUNNING),
    HALF_MARATHON(Category.RUNNING),
    MARATHON(Category.RUNNING),
    FREE_RUNNING(Category.RUNNING),

    BODYBUILDING(Category.GYM),
    FUNCTIONAL(Category.GYM),
    CALISTHENICS(Category.GYM),

    /**
     * A number on the scale to reach.
     *
     * <p>The only goal that carries a value, which is why {@link #needsTargetWeight()} exists: the
     * page shows an input beside this one and nothing beside the others, and the guardrail in
     * {@code WeightGuardrail} only has an opinion about this one.
     */
    WEIGHT_TARGET(Category.WEIGHT),

    /** Same weight, different composition — so deliberately no number attached. */
    BODY_RECOMPOSITION(Category.WEIGHT);

    /** How the goals group, on the page and in the dashboard's decisions. */
    public enum Category {
        RUNNING, GYM, WEIGHT;

        public String messageSuffix() {
            return name().toLowerCase();
        }
    }

    private final Category category;

    AthleteGoal(Category category) {
        this.category = category;
    }

    public Category category() {
        return category;
    }

    /** The stored value, and the form value. Short enough for the column, stable enough to store. */
    public String id() {
        return name();
    }

    /**
     * Message key suffix. Deriving the key from the value is what makes a label impossible to
     * forget: {@code AthleteGoalTest} walks every value and fails the build if either bundle is
     * missing one, which is the same guard {@code SportTypeTest} exists for after an athlete saw
     * {@code ??SPORT.WEIGHTTRAINING_IT??} where the name of their workout should have been.
     */
    public String messageSuffix() {
        return name().toLowerCase();
    }

    /** Whether this goal is meaningless without a number beside it. */
    public boolean needsTargetWeight() {
        return this == WEIGHT_TARGET;
    }

    /** Every goal in one category, in declaration order, for the page to render a group. */
    public static List<AthleteGoal> of(Category category) {
        return Arrays.stream(values()).filter(goal -> goal.category == category).toList();
    }

    /**
     * The value with this id, or null when it is not one of ours.
     *
     * <p>Null rather than an exception: an unknown id is a stale page or a hand-edited form, and the
     * right response is to ignore that checkbox, not to fail the whole save.
     */
    public static AthleteGoal fromId(String id) {
        if (id == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(goal -> goal.name().equalsIgnoreCase(id.strip()))
                .findFirst().orElse(null);
    }
}
