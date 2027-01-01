package app.myono.dto;

import app.myono.model.NutritionSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * One day of eating, as the card reads it.
 *
 * <p>Totals are summed here rather than in SQL because every one of them has to treat null as
 * "unknown" and not as zero, and because the card needs both the total and the rows it came from —
 * a number an athlete cannot break down is a number they cannot correct.
 *
 * @param targets the day's targets, which may be {@link Targets#exist()} false when the profile has
 *                no weight; the card then shows amounts without a ceiling rather than progress
 *                against a figure invented from nothing
 */
public record NutritionDay(LocalDate day, List<Entry> entries, Targets targets) {

    /** How many meals are in view before «e altri N». */
    private static final int IN_VIEW = 2;

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public NutritionDay {
        entries = entries == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(entries));
    }

    /**
     * One logged meal or drink.
     *
     * @param reused true when these figures were copied from an earlier entry of the athlete's own
     *               instead of being estimated again — shown on the row, because the athlete is asked
     *               to economise on interactions and this is where economising is visible
     * @param items  gli alimenti che la stima ha visto, uno per uno (V198, 03/11): li mostra il foglio «Correggi il
     *               pasto»; vuoto per un pasto di prima, e dove la pagina non li legge (lo storico, ieri)
     */
    public record Entry(UUID id, String description, Integer kcal, BigDecimal carbsG,
            BigDecimal proteinG, BigDecimal fatG, NutritionSource source,
            boolean reused, Instant loggedAt, List<MealItem> items) {

        public Entry {
            items = items == null ? List.of() : List.copyOf(items);
        }

        /** Un pasto senza alimenti. */
        public Entry(UUID id, String description, Integer kcal, BigDecimal carbsG, BigDecimal proteinG,
                BigDecimal fatG, NutritionSource source, boolean reused, Instant loggedAt) {
            this(id, description, kcal, carbsG, proteinG, fatG, source, reused, loggedAt, List.of());
        }

        /** Lo stesso pasto con i suoi alimenti, letti a parte per tutti i pasti della pagina. */
        public Entry withItems(List<MealItem> found) {
            return new Entry(id, description, kcal, carbsG, proteinG, fatG, source, reused, loggedAt, found);
        }

        /** The meal's macros as the parts of its calories: the dial of «Correggi il pasto». */
        public MacroSplit split() {
            return MacroSplit.of(proteinG, carbsG, fatG);
        }

        /** How much of what can be eaten today this meal took: the instrument on its row. */
        public Bar ofTheDay(Integer allowedKcal) {
            return Bar.of(kcal, allowedKcal);
        }
    }

    /**
     * The day's targets, or nothing at all when the profile cannot support an estimate.
     *
     * @param custom true when at least one of these is a figure the athlete set themselves rather
     *               than one derived from their profile - the card says so, because a number you
     *               typed and a number we guessed deserve different amounts of trust
     * @param apart  true when the calories the athlete typed and the calories of the macros are more
     *               than 100 kcal apart (Davide, 25/09, S-078): the card shows a warning, and the
     *               coaches measure what was eaten against the calories
     */
    public record Targets(Integer kcal, Integer carbsG, Integer proteinG, Integer fatG,
            boolean custom, boolean apart) {

        /**
         * The line every coach that reads the targets adds when they are {@link #apart}: one
         * sentence, written once, so the chat and the home cannot say it two ways.
         */
        public static final String APART_FOR_THE_COACH = "- The athlete's own macro targets do not add up"
                + " to their calorie target: measure what they eat against the calories, which the rest"
                + " depends on, and do not recompute the macros for them.\n";

        public boolean exist() {
            return kcal != null;
        }

        /** The macro targets as the parts of their calories: the dial of the targets' sheet. */
        public MacroSplit split() {
            return MacroSplit.of(proteinG, carbsG, fatG);
        }

        /** What the three macro targets are worth in kcal, for the warning that names both numbers. */
        public Integer macroKcal() {
            if (carbsG == null || proteinG == null || fatG == null) {
                return null;
            }
            return proteinG * 4 + carbsG * 4 + fatG * 9;
        }
    }

    public int totalKcal() {
        return entries.stream().filter(e -> e.kcal() != null).mapToInt(Entry::kcal).sum();
    }

    public BigDecimal totalCarbsG() {
        return sum(Entry::carbsG);
    }

    public BigDecimal totalProteinG() {
        return sum(Entry::proteinG);
    }

    public BigDecimal totalFatG() {
        return sum(Entry::fatG);
    }

    private BigDecimal sum(java.util.function.Function<Entry, BigDecimal> field) {
        return entries.stream().map(field).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(0, java.math.RoundingMode.HALF_UP);
    }

    /**
     * How many of the day's entries are behind the fold.
     *
     * <p>The card shows the newest {@value #IN_VIEW} meals and hides the rest, so the control that reveals them has to
     * say how many there are: "e altri 4" is a reason to press it, "espandi" is not. Zero when there
     * is nothing hidden, and the control is not drawn at all.
     */
    public int hiddenEntries() {
        return Math.max(0, entries.size() - IN_VIEW);
    }

    /** The meals always on screen, newest first: two since 01/01, with the redrawn details of the food. */
    public List<Entry> entriesInView() {
        return entries.subList(0, Math.min(IN_VIEW, entries.size()));
    }

    /** The newest entry. */
    public Entry newestEntry() {
        return entries.isEmpty() ? null : entries.get(0);
    }

    /** Everything under it, in the same order. */
    public List<Entry> olderEntries() {
        return entries.size() <= IN_VIEW ? List.of() : entries.subList(IN_VIEW, entries.size());
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /**
     * How full a bar should be, 0 to 100.
     *
     * <p>Capped at 100 rather than allowed to overflow: a bar wider than its track is a rendering
     * bug, and the number beside it already says the athlete went over. And never below zero: the
     * calories net of training are negative after a run before breakfast, and a class
     * {@code fill--15} does not exist - the bar would have been drawn at its natural width, full.
     * Zero when there is no target, so a bar with nothing to measure against stays empty instead of
     * looking complete.
     */
    public static int percent(Number amount, Integer target) {
        if (target == null || target <= 0 || amount == null) {
            return 0;
        }
        return (int) Math.max(0, Math.min(100, Math.round(amount.doubleValue() * 100.0 / target)));
    }

    /**
     * One bar of the monitor and the number beside it. The calories and the three macronutrients
     * all read it from here, because the rule is one (Davide, 25/09): past the target the bar stays
     * full and the number changes colour.
     *
     * @param fill how full, 0 to 100 in steps of five: the {@code fill-N} class of the stylesheet,
     *             because the CSP blocks a width written into the page
     * @param over the number is past the target - more than it, not equal: 2300 of 2300 is on it
     * @param percent the real share of the target, rounded and NOT capped - 115 when 15 over, 0 with no target:
     *                the bar stops at full, the figure written on the tile does not («51%» in the mock)
     */
    public record Bar(int fill, boolean over, int percent) {

        /** How much of a bar of thirty-three ticks is lit, in its drawing's units: six a tick, one at least for what counts. */
        public int litTicks() {
            return percent <= 0 ? 0 : Math.max(1, Math.min(33, Math.round(percent * 33 / 100f))) * 6;
        }

        /** The dashes of a small instrument lit for this share. */
        public String lit() {
            return RingTicks.lit(percent / 100.0);
        }

        /** A quantity against its target; empty and never over when there is no target. */
        public static Bar of(Number amount, Integer target) {
            boolean over = target != null && target > 0 && amount != null
                    && amount.doubleValue() > target;
            boolean measurable = target != null && target > 0 && amount != null;
            int real = measurable ? (int) Math.max(0, Math.round(amount.doubleValue() * 100.0 / target)) : 0;
            return new Bar(NutritionDay.percent(amount, target) / 5 * 5, over, real);
        }
    }

    /**
     * The three macronutrients, in the order the card draws their rings under the calories' bar
     * ({@link CalorieBalance#bar}; rings since 01/12, bars until then), so the template holds no list of its own.
     *
     * <p><b>There were four, and hydration is gone from the monitor.</b> It was the only bar
     * measuring something this application cannot see: kilocalories, carbohydrate, protein and fat
     * come from a photograph or from what the athlete typed, and millilitres of water come from
     * neither — nobody photographs a glass of water, so the bar sat at zero for most people on most
     * days and made the other three look like part of a broken set.
     *
     * <p>What is stored does not change: a meal logged with a drink in it still keeps its
     * millilitres on the entry. It is the monitor that stops claiming to measure something it was
     * never being told — the bar, its target, and the box for setting that target, which is a
     * setting whose effect had nowhere left to appear.
     */
    public List<Macro> macros() {
        // Le proteine per prime dal 01/12, come nel mock del box approvato da Luca (i tre anelli: proteine, carboidrati, grassi).
        return List.of(
                new Macro("protein", totalProteinG(), targets.proteinG(), "g"),
                new Macro("carbs", totalCarbsG(), targets.carbsG(), "g"),
                new Macro("fat", totalFatG(), targets.fatG(), "g"));
    }

    /**
     * One bar.
     *
     * @param id the CSS and message-key suffix — carbs, protein, fat — which is what gives each row
     *           its own colour without the template naming any colour itself
     */
    public record Macro(String id, Number amount, Integer target, String unit) {

        public Bar bar() {
            return Bar.of(amount, target);
        }

        /** Rounded for display: nobody logs a third of a gram. */
        public long rounded() {
            return Math.round(amount.doubleValue());
        }
    }
}
