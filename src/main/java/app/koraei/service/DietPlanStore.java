package app.koraei.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.koraei.dto.WrittenDiet;
import app.koraei.model.DietPlan;
import app.koraei.model.DietPlanSource;
import app.koraei.repository.DietPlanRepository;
import app.koraei.util.IdGenerator;

/**
 * Keeps the athlete's eating plans, whoever wrote them.
 *
 * <p>Every source is read through the same normalized JSON parser. A newly imported professional
 * sheet deliberately replaces every older plan, while the legacy writer path may retain its bounded
 * history. Keeping both policies here makes the retention boundary explicit instead of hiding it in
 * controllers or model callbacks.
 */
@Service
public class DietPlanStore {

    private static final Logger log = LoggerFactory.getLogger(DietPlanStore.class);

    /**
     * How many plans an account keeps.
     *
     * <p>Producing one costs an interaction, so the previous plan is kept rather than overwritten —
     * somebody who prefers last week's should not have lost it by asking for another. Past this many
     * the oldest goes, the same rolling register the workouts use.
     */
    static final int MOST_PLANS_PER_USER = 10;

    private final DietPlanRepository plans;
    private final IdGenerator ids;
    private final ObjectMapper json;

    public DietPlanStore(DietPlanRepository plans, IdGenerator ids, ObjectMapper json) {
        this.plans = plans;
        this.ids = ids;
        this.json = json;
    }

    /** The plan on file, with the day it was written and where it came from. */
    @Transactional(readOnly = true)
    public WrittenDiet current(UUID userId) {
        return plans.findFirstByUserIdOrderByCreatedAtDesc(userId).map(stored -> {
            try {
                WrittenDiet read = json.readValue(stored.getPlanJson(), WrittenDiet.class);
                return new WrittenDiet(stored.getCreatedAt(), read.kcal(), read.proteinG(),
                        read.carbsG(), read.fatG(), read.meals(), read.note(), stored.getSource());
            } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
                // A row written by an older shape of this record. Better an empty page with the
                // button on it than a stack trace over somebody's breakfast.
                log.warn("Stored diet plan for user {} could not be read: {}", userId, e.toString());
                return null;
            }
        }).orElse(null);
    }

    /**
     * Keeps a plan, and retires the oldest when the account is at its ceiling.
     *
     * <p>What is stored is the normalised document rather than the model's raw reply, so the page can
     * never render something the parser rejected.
     */
    @Transactional
    public void keep(UUID userId, WrittenDiet written, DietPlanSource source) {
        long held = plans.countByUserId(userId);
        if (held >= MOST_PLANS_PER_USER) {
            plans.deleteAll(plans.findByUserIdOrderByCreatedAtAsc(
                    userId, PageRequest.of(0, (int) (held - MOST_PLANS_PER_USER + 1))));
        }
        String document;
        try {
            document = json.writeValueAsString(written);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("Could not serialise the diet plan for user {}: {}", userId, e.toString());
            return;
        }
        plans.save(new DietPlan(ids.newId(), userId, document, written.kcal(), written.proteinG(),
                written.carbsG(), written.fatG(), source));
        log.info("Kept a {} eating plan of {} meal(s) for user {}",
                source, written.meals().size(), userId);
    }

    /**
     * Replaces every plan previously stored for this athlete with one newly imported plan.
     *
     * <p>Serialization happens before deletion. If the normalized document cannot be serialized,
     * the current plan remains untouched; the UI may therefore truthfully describe a successful
     * import as a permanent replacement.
     */
    @Transactional
    public boolean replace(UUID userId, WrittenDiet written, DietPlanSource source) {
        String document = serialize(userId, written);
        if (document == null) {
            return false;
        }
        plans.deleteAllByUserId(userId);
        plans.save(new DietPlan(ids.newId(), userId, document, written.kcal(), written.proteinG(),
                written.carbsG(), written.fatG(), source));
        log.info("Replaced the eating plan with a {} plan of {} meal(s) for user {}",
                source, written.meals().size(), userId);
        return true;
    }

    /**
     * Updates one meal in the authenticated athlete's current normalized plan.
     *
     * <p>The browser sends a canonical day and an ordinal within that day, never a database id.
     * Both are resolved only after selecting the current row by tenant id. Food names and amounts
     * are sanitized with the same one-line rule used for Vision output and bounded by the DTO
     * limits before the complete JSON document is replaced atomically.
     */
    @Transactional
    public boolean updateMeal(UUID userId, String dayValue, int mealIndex, String name,
            String alternative, List<String> foods, List<String> amounts) {
        if (mealIndex < 0 || foods == null || amounts == null || foods.isEmpty()
                || foods.size() != amounts.size()
                || foods.size() > WrittenDiet.MAX_DISHES_PER_MEAL) {
            return false;
        }

        DayOfWeek day = null;
        if (dayValue != null && !dayValue.isBlank()) {
            try {
                day = DayOfWeek.valueOf(dayValue.strip().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException invalidDay) {
                return false;
            }
        }

        DietPlan stored = plans.findFirstByUserIdOrderByCreatedAtDesc(userId).orElse(null);
        if (stored == null) {
            return false;
        }

        WrittenDiet current;
        try {
            current = json.readValue(stored.getPlanJson(), WrittenDiet.class);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException unreadable) {
            log.warn("Stored diet plan for user {} could not be edited: {}", userId, unreadable.toString());
            return false;
        }
        if (current.meals() == null || current.meals().isEmpty()) {
            return false;
        }

        int target = -1;
        int ordinal = 0;
        for (int i = 0; i < current.meals().size(); i++) {
            if (Objects.equals(current.meals().get(i).day(), day)) {
                if (ordinal == mealIndex) {
                    target = i;
                    break;
                }
                ordinal++;
            }
        }
        if (target < 0) {
            return false;
        }

        String safeName = requiredLine(name, WrittenDiet.MAX_NAME);
        if (safeName == null) {
            return false;
        }
        List<WrittenDiet.Dish> dishes = new ArrayList<>();
        for (int i = 0; i < foods.size(); i++) {
            String food = requiredLine(foods.get(i), WrittenDiet.MAX_FOOD);
            if (food == null) {
                return false;
            }
            dishes.add(new WrittenDiet.Dish(food, optionalLine(amounts.get(i), WrittenDiet.MAX_AMOUNT)));
        }

        WrittenDiet.Meal previous = current.meals().get(target);
        List<WrittenDiet.Meal> changedMeals = new ArrayList<>(current.meals());
        changedMeals.set(target, new WrittenDiet.Meal(previous.day(), safeName, previous.at(),
                List.copyOf(dishes), previous.kcal(),
                optionalLine(alternative, WrittenDiet.MAX_ALTERNATIVE)));
        WrittenDiet changed = new WrittenDiet(current.writtenAt(), current.kcal(), current.proteinG(),
                current.carbsG(), current.fatG(), List.copyOf(changedMeals), current.note(),
                current.source());

        String document = serialize(userId, changed);
        if (document == null) {
            return false;
        }
        stored.replacePlanJson(document);
        plans.save(stored);
        log.info("Updated meal {} of day {} in the eating plan for user {}",
                mealIndex, day == null ? "EVERY_DAY" : day, userId);
        return true;
    }

    private String requiredLine(String value, int max) {
        String safe = optionalLine(value, max);
        return safe == null || safe.isBlank() ? null : safe;
    }

    private String optionalLine(String value, int max) {
        String safe = AiPhotoRules.sanitize(value);
        if (safe.isBlank()) {
            return null;
        }
        return safe.length() > max ? safe.substring(0, max) : safe;
    }

    private String serialize(UUID userId, WrittenDiet written) {
        try {
            return json.writeValueAsString(written);
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("Could not serialise the diet plan for user {}: {}", userId, e.toString());
            return null;
        }
    }
}
