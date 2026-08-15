package app.koraei.dto;

import java.time.Instant;
import java.util.List;

/**
 * A written eating plan, in the shape the page draws it.
 *
 * <p>The amounts are text — "80 g", "200 ml", "2 uova" — and not numbers, which is a decision rather
 * than a shortcut. Davide asked for grammages and the plan has them; it also has eggs, slices of
 * bread and spoons of oil, and forcing those into a grams column would either lose them or invent a
 * weight for them. The instruction to the coach is that every dish carries an amount somebody can act
 * on, and this record carries whatever it wrote.
 *
 * @param writtenAt when it was produced
 * @param source    who wrote it — Koræi, or a professional whose sheet was photographed. Null on a
 *                  plan that has only just been parsed and not yet stored
 * @param meals     the day, in the order it is eaten
 * @param note      anything the coach wanted to say about the plan as a whole; may be null
 */
public record WrittenDiet(Instant writtenAt, Integer kcal, Short proteinG, Short carbsG, Short fatG,
        List<Meal> meals, String note, app.koraei.model.DietPlanSource source) {

    /** How much of a plan is worth storing at all. */
    public static final int MAX_MEALS = 8;
    public static final int MAX_DISHES_PER_MEAL = 10;
    public static final int MAX_NAME = 60;
    public static final int MAX_AMOUNT = 40;
    public static final int MAX_FOOD = 120;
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

    /** True when the plan was transcribed from a professional's sheet rather than written here. */
    public boolean isScanned() {
        return source == app.koraei.model.DietPlanSource.SCANNED;
    }

    /** The message-key suffix for where it came from. */
    public String sourceSuffix() {
        return source == null ? "coach" : source.messageSuffix();
    }

    /**
     * One meal.
     *
     * @param at        the hour it is suggested for, as text, or null — a plan that says "07:30" is
     *                  more use than one that says "breakfast", and a plan that says nothing about the
     *                  hour is still a plan
     * @param alternative one swap for the whole meal, so the plan survives a day without those
     *                  ingredients in the house; may be null
     */
    public record Meal(String name, String at, List<Dish> dishes, Integer kcal, String alternative) {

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
