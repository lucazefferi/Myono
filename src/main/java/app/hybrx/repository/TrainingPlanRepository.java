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

    /**
     * Le sedute già fatte da una voce di scheda prendono il collegamento che l'atleta le ha appena dato, o lo perdono
     * con «Scollega» (05/10, scan del ramo del catalogo): senza, le sedute di prima restavano per nome e quelle nuove
     * per esercizio, e nei record comparivano due righe con lo stesso nome. Si spostano solo le sedute che erano la
     * voce com'era fino a ora ({@code previous}): una sostituita nel tracker con un esercizio più leggero non era lei,
     * e quelle di un esercizio che la voce era prima di un «Sostituisci» restano a lui. L'atleta dentro la query.
     *
     * @param previous l'esercizio a cui la voce era collegata fino a ora, o null se era libera
     * @param catalogId l'esercizio del catalogo, o null per scollegarle
     * @return quante sedute ha toccato
     */
    @Modifying
    @Query(value = """
            UPDATE workout_exercise_notes n SET catalog_id = :catalogId
              FROM workout_sessions s
             WHERE s.id = n.session_id AND s.user_id = :userId
               AND n.plan_exercise_id = :planExerciseId AND n.replaced_from IS NULL
               AND n.catalog_id IS NOT DISTINCT FROM CAST(:previous AS VARCHAR)
            """, nativeQuery = true)
    int linkTheSessionsOf(@Param("userId") UUID userId, @Param("planExerciseId") UUID planExerciseId,
            @Param("previous") String previous, @Param("catalogId") String catalogId);
}
