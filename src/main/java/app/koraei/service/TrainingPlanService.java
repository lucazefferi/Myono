package app.koraei.service;

import app.koraei.dto.PlanExerciseView;
import app.koraei.dto.PlanSetView;
import app.koraei.dto.TrainingPlanView;
import app.koraei.model.TrainingPlan;
import app.koraei.model.TrainingPlanExercise;
import app.koraei.repository.TrainingPlanRepository;
import app.koraei.util.IdGenerator;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An athlete's gym schedules: read them, and change one piece at a time.
 *
 * <p>Every method starts from a plan belonging to the caller, found by {@code (id, userId)}.
 * Exercises and sets are then reached inside that object, so an id from somebody else's schedule
 * simply is not there and the operation does nothing — no separate ownership check to write, and
 * none to forget.
 *
 * <p>Nothing here throws when an id is unknown. A page left open whose Delete button refers to a set
 * already gone should do nothing and say so, not show the athlete a stack trace.
 */
@Service
public class TrainingPlanService {

    private static final Logger log = LoggerFactory.getLogger(TrainingPlanService.class);

    /** How many schedules the dashboard shows before sending the athlete to the full list. */
    public static final int RECENT_ON_DASHBOARD = 3;

    /**
     * A ceiling on schedules per athlete.
     *
     * <p>Not a product opinion — nobody follows fifty routines — but the only thing standing between
     * a stuck form-resubmit and an unbounded table.
     */
    private static final int MAX_PLANS_PER_USER = 50;

    private final TrainingPlanRepository plans;
    private final IdGenerator ids;

    public TrainingPlanService(TrainingPlanRepository plans, IdGenerator ids) {
        this.plans = plans;
        this.ids = ids;
    }

    /**
     * The athlete's most recently touched schedules, for the dashboard card.
     *
     * <p>Returns records rather than entities: {@code open-in-view} is off, so an entity reaching a
     * template would fail the moment it touched a lazy field, and a view that can only read a DTO
     * cannot accidentally write anything either (spec §4.4).
     */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> recent(UUID userId) {
        return plans.findByUserIdOrderByUpdatedAtDesc(userId, PageRequest.of(0, RECENT_ON_DASHBOARD))
                .stream().map(TrainingPlanService::toView).toList();
    }

    /** All of them, newest first, for the list page. */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> all(UUID userId) {
        return plans.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(TrainingPlanService::toView).toList();
    }

    /** How many there are, so the dashboard knows whether the list holds more than it showed. */
    @Transactional(readOnly = true)
    public long count(UUID userId) {
        return plans.countByUserId(userId);
    }

    @Transactional(readOnly = true)
    public Optional<TrainingPlanView> find(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId).map(TrainingPlanService::toView);
    }

    /**
     * Starts a new schedule.
     *
     * @return its id, or empty when the athlete is already at the ceiling
     */
    @Transactional
    public Optional<UUID> create(UUID userId, String name) {
        if (plans.countByUserId(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; not creating another", userId);
            return Optional.empty();
        }
        TrainingPlan plan = new TrainingPlan(ids.newId(), userId, clean(name, "Scheda", 120));
        plans.save(plan);
        return Optional.of(plan.getId());
    }

    @Transactional
    public void rename(UUID userId, UUID planId, String name) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> plan.rename(clean(name, "Scheda", 120)));
    }

    @Transactional
    public void delete(UUID userId, UUID planId) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> {
            plans.delete(plan);
            log.info("Training plan {} deleted for user {}", planId, userId);
        });
    }

    @Transactional
    public void addExercise(UUID userId, UUID planId, String name, String notes) {
        plans.findByIdAndUserId(planId, userId)
                .ifPresent(plan -> plan.addExercise(ids.newId(),
                        clean(name, "Esercizio", 120), clean(notes, null, 300)));
    }

    @Transactional
    public void removeExercise(UUID userId, UUID planId, UUID exerciseId) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> plan.removeExercise(exerciseId));
    }

    @Transactional
    public void addSet(UUID userId, UUID planId, UUID exerciseId, String reps,
            BigDecimal weightKg, Short restSeconds) {
        plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .ifPresent(exercise ->
                        exercise.addSet(ids.newId(), clean(reps, null, 20), weightKg, restSeconds));
    }

    @Transactional
    public void removeSet(UUID userId, UUID planId, UUID exerciseId, UUID setId) {
        plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .ifPresent(exercise -> exercise.removeSet(setId));
    }

    /** Ticks or unticks one set: the check-off done during the workout. */
    @Transactional
    public void toggleSet(UUID userId, UUID planId, UUID exerciseId, UUID setId) {
        plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .ifPresent(exercise -> exercise.toggleSet(setId));
    }

    /** Unticks everything, for starting the same schedule again next week. */
    @Transactional
    public void clearTicks(UUID userId, UUID planId) {
        plans.findByIdAndUserId(planId, userId).ifPresent(TrainingPlan::clearTicks);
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
        return new TrainingPlanView(plan.getId(), plan.getName(),
                plan.getExercises().stream().map(TrainingPlanService::toView).toList(),
                plan.completedSets(), plan.totalSets(), plan.getUpdatedAt());
    }

    private static PlanExerciseView toView(TrainingPlanExercise exercise) {
        return new PlanExerciseView(exercise.getId(), exercise.getName(), exercise.getNotes(),
                exercise.getSets().stream()
                        .map(set -> new PlanSetView(set.getId(), set.getPosition(), set.getReps(),
                                set.getWeightKg(), set.getRestSeconds(), set.isCompleted()))
                        .toList());
    }
}
