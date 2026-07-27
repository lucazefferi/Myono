package app.koraei.repository;

import app.koraei.model.TrainingPlan;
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
    List<TrainingPlan> findByUserIdOrderByUpdatedAtDesc(UUID userId, Pageable pageable);

    List<TrainingPlan> findByUserIdOrderByUpdatedAtDesc(UUID userId);

    long countByUserId(UUID userId);
}
