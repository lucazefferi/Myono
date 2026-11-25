package app.myono.repository;

import app.myono.model.TrainingPlan;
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
     * Per ogni scheda dell'atleta fra queste: l'id, l'ultima modifica, quanti esercizi ha e quanti sono già stati letti (13/11,
     * l'impronta della scheda del giorno sui riquadri della Home, {@code ScheduledSessions.fingerprint}). Una query, con il conto
     * fatto dal database; una scheda senza esercizi c'è lo stesso, con zero e zero.
     */
    @Query("""
            SELECT p.id, p.updatedAt, COUNT(e.id), COALESCE(SUM(CASE WHEN e.muscleLoad IS NULL THEN 0 ELSE 1 END), 0)
            FROM TrainingPlan p LEFT JOIN p.exercises e
            WHERE p.userId = :userId AND p.id IN :ids
            GROUP BY p.id, p.updatedAt
            """)
    List<Object[]> editionsOf(@Param("userId") UUID userId, @Param("ids") java.util.Collection<UUID> ids);

    /**
     * The athlete's library, in the order they put it in.
     *
     * <p>Position first and the last edit second, which is what makes an unplaced schedule - position
     * zero, straight out of {@code create} - arrive at the top where a new schedule has always been,
     * and the placed ones keep the order they were dragged into. See V68.
     */
    List<TrainingPlan> findByUserIdOrderByPositionAscUpdatedAtDesc(UUID userId, Pageable pageable);

    List<TrainingPlan> findByUserIdOrderByPositionAscUpdatedAtDesc(UUID userId);

    /**
     * Quante schede ha l'atleta, senza quelle che un piano ha scritto dal catalogo degli allenamenti (V252): è il conto
     * del tetto delle schede. Quelle del catalogo non lo consumano - un piano di Hyrox e CrossFit ne scrive anche
     * trenta, e toglierebbero il posto alle schede che l'atleta scrive da sé - e hanno il loro limite nel catalogo: una
     * per allenamento e livello.
     */
    long countByUserIdAndFromWorkoutIsNull(UUID userId);

    /**
     * Le schede che il piano ha scritto dal catalogo degli allenamenti (V252), per ritrovarle, dalla più vecchia: se due
     * portano lo stesso segno - una ripristinata dal Cestino dopo che ne era nata un'altra - vale sempre la prima.
     */
    List<TrainingPlan> findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(UUID userId);

    /**
     * Le prime schede dell'atleta senza quelle scritte dal catalogo degli allenamenti (V252): la carta della dashboard,
     * dove le sue schede non devono sparire dietro a quelle che un piano ha appena scritto.
     */
    List<TrainingPlan> findByUserIdAndFromWorkoutIsNullOrderByPositionAscUpdatedAtDesc(UUID userId, Pageable pageable);

    /**
     * Le prime schede dell'atleta in questi sport: quelle di palestra per il coach. Il filtro sta nella query e non dopo
     * la pagina: con dieci schede a blocchi più recenti la pagina tornava vuota, e il coach non vedeva nessuna scheda.
     */
    List<TrainingPlan> findByUserIdAndSportInOrderByPositionAscUpdatedAtDesc(UUID userId,
            java.util.Collection<app.myono.model.SportType> sports, Pageable pageable);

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
