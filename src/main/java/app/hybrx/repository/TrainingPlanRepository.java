package app.hybrx.repository;

import app.hybrx.model.TrainingPlan;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * An athlete's schedules.
 *
 * <p>Every finder takes the tenant id — there is deliberately no way to fetch a plan by its id
 * alone. Exercises and sets have no repository at all: they are reached through the plan, which is
 * what makes it impossible to load one without having proved who is asking (spec §7.6).
 */
public interface TrainingPlanRepository extends JpaRepository<TrainingPlan, UUID> {

    Optional<TrainingPlan> findByIdAndUserId(UUID id, UUID userId);

    /** La scheda del test di forza dell'atleta (V211), se c'è: una sola, per l'indice unico. */
    Optional<TrainingPlan> findFirstByUserIdAndStrengthTestTrue(UUID userId);

    /** Le schede di questi id che sono dell'atleta, in una query: chi le controlla confronta quante ne tornano. */
    List<TrainingPlan> findByUserIdAndIdIn(UUID userId, java.util.Collection<UUID> ids);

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

    /**
     * Gli esercizi del catalogo che l'atleta ha su una scheda con un carico scritto: quelli che fa davvero, e su cui
     * la scheda nuova tiene la continuità ({@code GymCandidates.score}). Una query, al più tanti id quanti sono gli
     * esercizi del catalogo.
     */
    @Query("""
            SELECT DISTINCT e.catalogId FROM TrainingPlan p JOIN p.exercises e JOIN e.sets s
            WHERE p.userId = :userId AND e.catalogId IS NOT NULL AND s.weightKg > 0
            """)
    List<String> catalogIdsWithALoad(@Param("userId") UUID userId);
}
