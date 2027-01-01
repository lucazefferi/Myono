package app.myono.dto;

/**
 * Three macros as the parts of their calories: the dial of «Correggi il pasto» and of the targets, and the bar of each food.
 *
 * <p>Calories and not grams (4, 4 and 9 a gram): a gram of fat weighs more than twice a gram of protein. The parts always fill
 * the whole, so rounding never leaves a dark tick between two colours.
 */
public record MacroSplit(int proteinG, int carbsG, int fatG) {

    /** The ticks of the dial: twice those of a small instrument. */
    public static final int TICKS = 72;

    /** From figures that may be missing: an unknown one weighs nothing. */
    public static MacroSplit of(Number protein, Number carbs, Number fat) {
        return new MacroSplit(grams(protein), grams(carbs), grams(fat));
    }

    private static int grams(Number value) {
        return value == null ? 0 : (int) Math.max(0, Math.round(value.doubleValue()));
    }

    public int kcal() {
        return proteinG * 4 + carbsG * 4 + fatG * 9;
    }

    /** The part of the calories one macro takes, in hundredths: «22% delle calorie». */
    public int percent(String macro) {
        return kcal() == 0 ? 0 : (int) Math.round(kcalOf(macro) * 100.0 / kcal());
    }

    /** The dashes of one macro's arc on the dial: it starts where the one before it ended. */
    public String arc(String macro) {
        int from = mark(before(macro), TICKS);
        return RingTicks.arc(from, mark(before(macro) + kcalOf(macro), TICKS) - from);
    }

    /** The dashes of a small instrument lit for this macro's part of the calories. */
    public String lit(String macro) {
        return RingTicks.lit(kcal() == 0 ? 0 : kcalOf(macro) / (double) kcal());
    }

    /** Where one macro starts on a bar a hundred wide. */
    public int start(String macro) {
        return mark(before(macro), 100);
    }

    /** How long it is on that bar. */
    public int length(String macro) {
        return mark(before(macro) + kcalOf(macro), 100) - start(macro);
    }

    private int mark(int kcal, int whole) {
        return kcal() == 0 ? 0 : (int) Math.round(kcal * (double) whole / kcal());
    }

    private int kcalOf(String macro) {
        return switch (macro) {
            case "protein" -> proteinG * 4;
            case "carbs" -> carbsG * 4;
            default -> fatG * 9;
        };
    }

    /** The calories of the macros drawn before this one: protein, carbohydrate, fat. */
    private int before(String macro) {
        return switch (macro) {
            case "protein" -> 0;
            case "carbs" -> proteinG * 4;
            default -> proteinG * 4 + carbsG * 4;
        };
    }
}
