package app.koraei.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import app.koraei.model.DietPlan;

/**
 * One athlete's written eating plans.
 *
 * <p>Every finder carries the tenant id and there is deliberately no {@code findById} of its own: a
 * plan describes what somebody eats and how much they weigh, and there is no read here that could
 * reach another athlete's (spec §7.6).
 */
public interface DietPlanRepository extends JpaRepository<DietPlan, UUID> {

    /** The one the page shows. */
    Optional<DietPlan> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    /** Newest first, paged: the older plans, and the ceiling's view of what to retire. */
    List<DietPlan> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable page);

    /** Oldest first, for retiring the excess when a new one is written. */
    List<DietPlan> findByUserIdOrderByCreatedAtAsc(UUID userId, Pageable page);

    long countByUserId(UUID userId);

    /** Permanent replacement on a new import, scoped to the authenticated tenant. */
    void deleteAllByUserId(UUID userId);
}
