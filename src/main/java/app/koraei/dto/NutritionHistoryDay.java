package app.koraei.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One past day of eating, as the seven-day history reads it.
 *
 * <p>Amounts only, no targets. The targets in force today are not the ones that were in force on
 * Tuesday — a weight change or an edited ceiling moves them — and re-deriving a past day's targets
 * from the current profile would print a comparison that never happened. What the athlete came for is
 * the shape of the week: how much, of what, on which days.
 *
 * <p>Totalled by delegating to {@link NutritionDay}, which is the one implementation of "what does a
 * day add up to". Summing here as well is how the history and the card come to disagree about
 * Tuesday.
 *
 * @param meals how many entries the day holds, so an empty day is visibly empty rather than a row of
 *              zeros that might be a bug
 */
public record NutritionHistoryDay(LocalDate day, int kcal, BigDecimal carbsG, BigDecimal proteinG,
        BigDecimal fatG, int waterMl, int meals) {

    public static NutritionHistoryDay of(LocalDate day, List<NutritionDay.Entry> entries) {
        // No targets, so a Targets with nothing in it: this is only ever asked for its totals.
        NutritionDay totals = new NutritionDay(day, entries,
                new NutritionDay.Targets(null, null, null, null, null, false));
        return new NutritionHistoryDay(day, totals.totalKcal(), totals.totalCarbsG(),
                totals.totalProteinG(), totals.totalFatG(), totals.totalWaterMl(), entries.size());
    }

    /** Nothing logged. The row says so in words rather than showing four zeros. */
    public boolean isEmpty() {
        return meals == 0;
    }
}
