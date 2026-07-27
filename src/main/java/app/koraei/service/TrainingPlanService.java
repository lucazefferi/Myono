package app.koraei.service;

import app.koraei.dto.PlanDayView;
import app.koraei.dto.PlanExerciseView;
import app.koraei.dto.TrainingPlanView;
import app.koraei.model.TrainingPlan;
import app.koraei.model.TrainingPlanDay;
import app.koraei.repository.TrainingPlanRepository;
import app.koraei.util.IdGenerator;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The athlete's gym routine: read it, and change it one piece at a time.
 *
 * <p>Every method starts from the plan belonging to the caller. Days and exercises are then found
 * inside that object, so an id from somebody else's routine simply is not there and the operation
 * does nothing — no separate ownership check to write, and none to forget.
 *
 * <p>Nothing here throws when an id is unknown. A stale page whose Delete button refers to an
 * exercise already gone should do nothing and say so, not show the athlete a stack trace.
 */
@Service
public class TrainingPlanService {

    private static final Logger log = LoggerFactory.getLogger(TrainingPlanService.class);

    /** Used when an athlete adds their first day before naming the plan. */
    private static final String DEFAULT_PLAN_NAME = "Routine";

    private final TrainingPlanRepository plans;
    private final IdGenerator ids;

    public TrainingPlanService(TrainingPlanRepository plans, IdGenerator ids) {
        this.plans = plans;
        this.ids = ids;
    }

    /**
     * The plan as the templates see it, or empty when the athlete has not made one.
     *
     * <p>Returns records rather than entities: {@code open-in-view} is off, so an entity reaching a
     * template would fail the moment it touched a lazy field, and a view that can only read a DTO
     * cannot accidentally write anything either (spec §4.4).
     */
    @Transactional(readOnly = true)
    public Optional<TrainingPlanView> find(UUID userId) {
        return plans.findByUserId(userId).map(TrainingPlanService::toView);
    }

    /** Renames the plan, creating it if this is the athlete's first act. */
    @Transactional
    public void rename(UUID userId, String name) {
        require(userId).rename(clean(name, DEFAULT_PLAN_NAME, 120));
    }

    @Transactional
    public void addDay(UUID userId, String name) {
        TrainingPlan plan = require(userId);
        plan.addDay(ids.newId(), clean(name, "Day " + (plan.getDays().size() + 1), 80));
    }

    @Transactional
    public void removeDay(UUID userId, UUID dayId) {
        plans.findByUserId(userId).ifPresent(plan -> {
            if (!plan.removeDay(dayId)) {
                log.debug("Day {} not in the plan of user {}; nothing removed", dayId, userId);
            }
        });
    }

    @Transactional
    public void addExercise(UUID userId, UUID dayId, String name, Short sets, String reps,
            Short restSeconds, String notes) {
        plans.findByUserId(userId)
                .flatMap(plan -> plan.day(dayId))
                .ifPresent(day -> day.addExercise(ids.newId(), clean(name, "Exercise", 120),
                        sets, clean(reps, null, 20), restSeconds, clean(notes, null, 300)));
    }

    @Transactional
    public void removeExercise(UUID userId, UUID dayId, UUID exerciseId) {
        plans.findByUserId(userId)
                .flatMap(plan -> plan.day(dayId))
                .ifPresent(day -> day.removeExercise(exerciseId));
    }

    /** Deletes the whole routine. */
    @Transactional
    public void delete(UUID userId) {
        plans.findByUserId(userId).ifPresent(plan -> {
            plans.delete(plan);
            log.info("Training plan deleted for user {}", userId);
        });
    }

    /**
     * The athlete's plan, created on first use.
     *
     * <p>Creating it implicitly rather than making them press "New plan" first: there is exactly one
     * per athlete, so the empty state and the button to leave it carry no information.
     */
    private TrainingPlan require(UUID userId) {
        return plans.findByUserId(userId).orElseGet(() -> {
            TrainingPlan created = new TrainingPlan(ids.newId(), userId, DEFAULT_PLAN_NAME);
            log.info("Training plan created for user {}", userId);
            return plans.save(created);
        });
    }

    /**
     * Trims, applies the fallback, and cuts to the column's length.
     *
     * <p>The truncation is the point: validation catches an over-long name on the form, but this is
     * the last line before the database, and a value that slipped past would fail the insert with a
     * constraint error rather than simply being shortened.
     */
    private static String clean(String value, String fallback, int maxLength) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.strip();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    private static TrainingPlanView toView(TrainingPlan plan) {
        return new TrainingPlanView(plan.getName(), plan.getDays().stream()
                .map(TrainingPlanService::toView)
                .toList());
    }

    private static PlanDayView toView(TrainingPlanDay day) {
        return new PlanDayView(day.getId(), day.getName(), day.getExercises().stream()
                .map(exercise -> new PlanExerciseView(exercise.getId(), exercise.getName(),
                        exercise.getSets(), exercise.getReps(), exercise.getRestSeconds(),
                        exercise.getNotes()))
                .toList());
    }
}
