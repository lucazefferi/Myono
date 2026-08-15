package app.koraei.service;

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
 * <p>Two things produce one now — the coach writing from their figures, and a photograph of a
 * nutritionist's sheet — and both store it the same way, retire the same oldest row at the same
 * ceiling, and read it back through the same parser. That is why this is a class and not two copies
 * of six lines: the second copy is the one that would stop retiring anything.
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
}
