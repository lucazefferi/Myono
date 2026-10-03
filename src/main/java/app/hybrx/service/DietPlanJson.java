package app.hybrx.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.WrittenDiet;

/**
 * Reads a model's reply into an eating plan, and refuses whatever is not one.
 *
 * <p>The Vision contract is hierarchical: weekday blocks are parsed independently and every meal is
 * tagged with the canonical day of its block. The stored document is normalised to one bounded list
 * because that is the shape the existing page already understands; the tag preserves the boundary.
 *
 * <p>The legacy top-level {@code meals} array remains readable for plans already stored before
 * weekday-aware scanning. It means one recurring day and never participates when {@code days} is
 * present, so a malformed new reply cannot bypass the weekday boundary through the old field.
 */
final class DietPlanJson {

    private static final Logger log = LoggerFactory.getLogger(DietPlanJson.class);

    private DietPlanJson() {
    }

    static WrittenDiet read(ObjectMapper json, String reply) {
        if (reply == null || reply.isBlank()) {
            return empty();
        }
        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            List<WrittenDiet.Meal> meals = root.has("days")
                    ? mealsByDay(root.path("days"))
                    : mealsIn(root.path("meals"), null);
            if (meals.isEmpty()) {
                return empty();
            }
            return new WrittenDiet(null,
                    // The column's range (chk_diet_kcal, 500-10000): below it a sheet of snacks, or a
                    // number read wrong, came back a 500 after the paid call (scan, giro 3, S-187).
                    atLeast(wholeNumber(root.path("kcal"), 10_000), 500),
                    shortNumber(root.path("proteinG")),
                    shortNumber(root.path("carbsG")),
                    shortNumber(root.path("fatG")),
                    meals,
                    text(root.path("notes"), WrittenDiet.MAX_NOTE),
                    null);
        } catch (Exception e) {
            // The class, never the text: Jackson's message quotes the token it could not read -
            // «Unrecognized token 'diabete'» - and that word is the athlete's (scan S-250).
            log.info("Diet plan reply was not usable JSON: {}", e.getClass().getSimpleName());
            return empty();
        }
    }

    /**
     * Parses each weekday as an isolated block.
     *
     * <p>Duplicate blocks are ignored after the first valid one instead of being appended. If at
     * least one real weekday exists, EVERY_DAY is ignored: a reply cannot combine a recurring block
     * with named weekdays and thereby leak meals into every day.
     */
    private static List<WrittenDiet.Meal> mealsByDay(JsonNode nodes) {
        if (!nodes.isArray()) {
            return List.of();
        }

        boolean hasWeekday = false;
        for (JsonNode node : nodes) {
            DayTag tag = dayTag(node.path("day"));
            if (tag.valid() && tag.day() != null) {
                hasWeekday = true;
                break;
            }
        }

        List<WrittenDiet.Meal> meals = new ArrayList<>();
        EnumSet<DayOfWeek> seen = EnumSet.noneOf(DayOfWeek.class);
        boolean everyDaySeen = false;
        for (JsonNode node : nodes) {
            DayTag tag = dayTag(node.path("day"));
            if (!tag.valid() || (hasWeekday && tag.day() == null)) {
                continue;
            }
            if (tag.day() == null) {
                if (everyDaySeen) {
                    continue;
                }
                everyDaySeen = true;
            } else if (!seen.add(tag.day())) {
                continue;
            }
            meals.addAll(mealsIn(node.path("meals"), tag.day()));
        }
        return List.copyOf(meals);
    }

    private static DayTag dayTag(JsonNode node) {
        if (!node.isTextual()) {
            return DayTag.INVALID;
        }
        String value = AiPhotoRules.sanitize(node.asText("")).toUpperCase(Locale.ROOT);
        if ("EVERY_DAY".equals(value)) {
            return new DayTag(true, null);
        }
        try {
            return new DayTag(true, DayOfWeek.valueOf(value));
        } catch (IllegalArgumentException unknownDay) {
            return DayTag.INVALID;
        }
    }

    private static List<WrittenDiet.Meal> mealsIn(JsonNode nodes, DayOfWeek day) {
        List<WrittenDiet.Meal> meals = new ArrayList<>();
        for (JsonNode node : nodes) {
            if (meals.size() >= WrittenDiet.MAX_MEALS) {
                break;
            }
            List<WrittenDiet.Dish> dishes = dishesIn(node.path("dishes"));
            if (dishes.isEmpty()) {
                continue;
            }
            meals.add(new WrittenDiet.Meal(
                    day,
                    text(node.path("name"), WrittenDiet.MAX_NAME),
                    text(node.path("at"), 8),
                    dishes,
                    wholeNumber(node.path("kcal"), 5_000),
                    text(node.path("alternative"), WrittenDiet.MAX_ALTERNATIVE)));
        }
        return List.copyOf(meals);
    }

    private static List<WrittenDiet.Dish> dishesIn(JsonNode node) {
        List<WrittenDiet.Dish> dishes = new ArrayList<>();
        for (JsonNode dish : node) {
            if (dishes.size() >= WrittenDiet.MAX_DISHES_PER_MEAL) {
                break;
            }
            String food = text(dish.path("food"), WrittenDiet.MAX_FOOD);
            if (food == null) {
                continue;
            }
            dishes.add(new WrittenDiet.Dish(food, text(dish.path("amount"), WrittenDiet.MAX_AMOUNT)));
        }
        return dishes;
    }

    private static WrittenDiet empty() {
        return new WrittenDiet(null, null, null, null, null, List.of(), null, null);
    }

    /** Sanitised and cut to the column, or null when there is nothing there. */
    private static String text(JsonNode node, int max) {
        if (!node.isTextual()) {
            return null;
        }
        String value = AiPhotoRules.sanitize(node.asText(""));
        if (value.isEmpty()) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }

    private static Integer atLeast(Integer value, int least) {
        return value != null && value >= least ? value : null;
    }

    private static Integer wholeNumber(JsonNode node, int max) {
        if (!node.isNumber()) {
            return null;
        }
        long value = node.asLong();
        return value > 0 && value <= max ? (int) value : null;
    }

    private static Short shortNumber(JsonNode node) {
        Integer value = wholeNumber(node, 2_000);
        return value == null ? null : value.shortValue();
    }

    private record DayTag(boolean valid, DayOfWeek day) {
        private static final DayTag INVALID = new DayTag(false, null);
    }
}
