package app.myono.dto;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A transcribed eating plan, in the shape the page draws it.
 *
 * <p>The amounts are text — "80 g", "200 ml", "2 uova" — and not numbers, which is a decision rather
 * than a shortcut. A nutritionist may write grams, units, slices or spoons; keeping the words avoids
 * inventing conversions that were never on the sheet.
 *
 * <p>A meal carries a canonical weekday when the photographed plan is weekly. A null weekday means
 * the sheet described one recurring day and remains the backwards-compatible meaning of plans saved
 * before weekday-aware scanning existed.
 *
 * @param writtenAt when it was produced
 * @param source    who wrote it. Null on a plan that has only just been parsed and not yet stored
 * @param meals     all meals, each optionally bound to one weekday
 * @param note      anything the professional wrote about the plan as a whole; may be null
 */
public record WrittenDiet(Instant writtenAt, Integer kcal, Short proteinG, Short carbsG, Short fatG,
        List<Meal> meals, String note, app.myono.model.DietPlanSource source) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WrittenDiet {
        meals = meals == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(meals));
    }

    /** Per-day limits keep one malformed model reply bounded without truncating the following day. */
    public static final int MAX_MEALS = 8;
    public static final int MAX_DISHES_PER_MEAL = 10;
    public static final int MAX_NAME = TextLimits.DIET_MEAL_NAME;
    public static final int MAX_AMOUNT = TextLimits.DIET_AMOUNT;
    public static final int MAX_FOOD = TextLimits.DIET_FOOD;
    public static final int MAX_ALTERNATIVE = TextLimits.DIET_ALTERNATIVE;
    public static final int MAX_NOTE = 600;

    public boolean exists() {
        return meals != null && !meals.isEmpty();
    }

    public boolean hasTotals() {
        return kcal != null;
    }

    public boolean hasNote() {
        return note != null && !note.isBlank();
    }

    /** True when the plan was transcribed from a professional's sheet. */
    public boolean isScanned() {
        return source == app.myono.model.DietPlanSource.SCANNED;
    }

    /** The message-key suffix for where it came from. */
    public String sourceSuffix() {
        return source == null ? "coach" : source.messageSuffix();
    }

    /**
     * The meals that apply to one local weekday.
     *
     * <p>This is the server-side boundary behind "Today you eat": when a plan has weekday tags,
     * nothing from another day can reach the view. An old or explicitly EVERY_DAY plan has no tags
     * and applies unchanged every day.
     */
    public List<Meal> mealsFor(DayOfWeek day) {
        if (meals == null || meals.isEmpty()) {
            return List.of();
        }
        boolean weekly = meals.stream().anyMatch(meal -> meal.day() != null);
        if (!weekly) {
            return List.copyOf(meals);
        }
        if (day == null) {
            return List.of();
        }
        return meals.stream().filter(meal -> day.equals(meal.day())).toList();
    }

    /** Groups the complete plan for the page, in calendar order and without mixing weekdays. */
    public List<PlanDay> days() {
        if (meals == null || meals.isEmpty()) {
            return List.of();
        }
        boolean weekly = meals.stream().anyMatch(meal -> meal.day() != null);
        if (!weekly) {
            return List.of(new PlanDay(null, List.copyOf(meals)));
        }

        List<PlanDay> grouped = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            List<Meal> onDay = mealsFor(day);
            if (!onDay.isEmpty()) {
                grouped.add(new PlanDay(day, onDay));
            }
        }
        return List.copyOf(grouped);
    }

    /** One visual weekday block in the complete plan. */
    public record PlanDay(DayOfWeek day, List<Meal> meals) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public PlanDay {
            meals = meals == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(meals));
        }

        public boolean hasWeekday() {
            return day != null;
        }

        public String messageKey() {
            return day == null ? null : "diet.weekday." + day.name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * One meal.
     *
     * @param day         canonical weekday, or null for a recurring EVERY_DAY/legacy plan
     * @param at          the suggested hour as text, or null
     * @param alternative one swap for the whole meal; may be null
     */
    public record Meal(DayOfWeek day, String name, String at, List<Dish> dishes, Integer kcal,
            String alternative) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Meal {
            dishes = dishes == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(dishes));
        }

        public boolean hasTime() {
            return at != null && !at.isBlank();
        }

        public boolean hasKcal() {
            return kcal != null;
        }

        public boolean hasAlternative() {
            return alternative != null && !alternative.isBlank();
        }
    }

    /** One thing on the plate, and how much of it. */
    public record Dish(String food, String amount) {

        public boolean hasAmount() {
            return amount != null && !amount.isBlank();
        }
    }
}
