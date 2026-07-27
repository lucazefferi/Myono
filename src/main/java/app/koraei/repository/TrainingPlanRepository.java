package app.koraei.repository;

import app.koraei.model.TrainingPlan;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The athlete's routine.
 *
 * <p>Only one finder, and it takes the tenant id — there is deliberately no way to fetch a plan by
 * its id alone. Days and exercises have no repository at all: they are reached through the plan,
 * which is what makes it impossible to load one without having proved who is asking (spec §7.6).
 */
public interface TrainingPlanRepository extends JpaRepository<TrainingPlan, UUID> {

    Optional<TrainingPlan> findByUserId(UUID userId);
}
