package app.hybrx.repository;

import app.hybrx.model.TrainingPlan;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * An athlete's schedules.
 *
 * <p>Every finder takes the tenant id — there is deliberately no way to fetch a plan by its id
 * alone. Exercises and sets have no repository at all: they are reached through the plan, which is
 * what makes it impossible to load one without having proved who is asking (spec §7.6).
 */
public interface TrainingPlanRepository extends JpaRepository<TrainingPlan, UUID> {

    Optional<TrainingPlan> findByIdAndUserId(UUID id, UUID userId);

    /** Newest first: the dashboard shows the top few, the list page shows them all. */
    /**
     * The athlete's library, in the order they put it in.
     *
     * <p>Position first and the last edit second, which is what makes an unplaced schedule - position
     * zero, straight out of {@code create} - arrive at the top where a new schedule has always been,
     * and the placed ones keep the order they were dragged into. See V68.
     */
    List<TrainingPlan> findByUserIdOrderByPositionAscUpdatedAtDesc(UUID userId, Pageable pageable);

    List<TrainingPlan> findByUserIdOrderByPositionAscUpdatedAtDesc(UUID userId);

    long countByUserId(UUID userId);
}
