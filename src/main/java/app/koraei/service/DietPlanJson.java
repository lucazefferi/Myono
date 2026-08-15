package app.koraei.service;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.koraei.dto.WrittenDiet;

/**
 * Reads a model's reply into an eating plan, and refuses whatever is not one.
 *
 * <p>Shared, because there are two ways a plan arrives and they must produce the same thing: the
 * coach writing one from the athlete's figures, and a photograph of the sheet a nutritionist gave
 * them. The JSON contract is identical - the second is asked to transcribe into the same shape - so
 * a second reader would be a second set of caps, a second decision about a meal with no dishes in
 * it, and eventually two plans that render differently for the same reason.
 *
 * <p>Same reasoning, and the same shape, as {@link GymExercisesJson}: one place that turns a reply
 * into rows, whether the reply came from a prompt or from a photograph.
 */
final class DietPlanJson {

    private static final Logger log = LoggerFactory.getLogger(DietPlanJson.class);

    private DietPlanJson() {
    }

    /**
     * Turns the reply into a plan, keeping only what is well-formed and within the caps.
     *
     * <p>Package-private so the tests can put a reply through it directly: everything interesting
     * here is what it does with a bad one, and reaching it through a mocked model would test the mock.
     *
     * <p>A meal with no dish is dropped rather than shown empty, and a dish with no food name is not
     * a dish. The amount is allowed to be missing on a single dish without losing the meal — the rule
     * says every dish carries one, and a plan that is ninety per cent right is still worth reading.
     */
    static WrittenDiet read(ObjectMapper json, String reply) {
        if (reply == null || reply.isBlank()) {
            return empty();
        }
        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            List<WrittenDiet.Meal> meals = new ArrayList<>();
            for (JsonNode node : root.path("meals")) {
                if (meals.size() >= WrittenDiet.MAX_MEALS) {
                    break;
                }
                List<WrittenDiet.Dish> dishes = dishesIn(node.path("dishes"));
                if (dishes.isEmpty()) {
                    continue;
                }
                meals.add(new WrittenDiet.Meal(
                        text(node.path("name"), WrittenDiet.MAX_NAME),
                        text(node.path("at"), 8),
                        dishes,
                        wholeNumber(node.path("kcal"), 5_000),
                        text(node.path("alternative"), 200)));
            }
            if (meals.isEmpty()) {
                return empty();
            }
            return new WrittenDiet(null,
                    wholeNumber(root.path("kcal"), 10_000),
                    shortNumber(root.path("proteinG")),
                    shortNumber(root.path("carbsG")),
                    shortNumber(root.path("fatG")),
                    meals,
                    text(root.path("notes"), WrittenDiet.MAX_NOTE),
                    null);
        } catch (Exception e) {
            log.info("Diet plan reply was not usable JSON: {}", e.toString());
            return empty();
        }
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
}
