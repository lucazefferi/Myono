package app.myono.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import app.myono.model.DietPlan;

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

    /**
     * The one the page shows, locked until the transaction ends: the read of a meal edit.
     *
     * <p>Un pasto della scheda si modifica leggendo tutto il JSON e riscrivendolo (26/09, taglio 6,
     * D7b): due modifiche di due pasti nello stesso istante leggevano la stessa scheda, e la seconda a
     * chiudere rimetteva il pasto che la prima aveva appena cambiato. Con il lucchetto la seconda
     * aspetta la prima e legge quello che ha scritto. L'atleta nella query, come ogni lettura qui; la
     * transazione che lo prende è corta, niente modello dentro ({@code ChatRepository.lockByIdAndUserId}).
     */
    default Optional<DietPlan> lockCurrent(UUID userId) {
        return lockNewest(userId, PageRequest.of(0, 1)).stream().findFirst();
    }

    /** {@link #lockCurrent}, con la pagina di una riga che JPQL scrive come {@code LIMIT}. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM DietPlan p WHERE p.userId = :userId ORDER BY p.createdAt DESC")
    List<DietPlan> lockNewest(@Param("userId") UUID userId, Pageable first);

    /**
     * Permanent replacement on a new import, and since 13/11 the removal of the plan ({@code DietPlanStore.forget}), scoped to
     * the authenticated tenant.
     *
     * @return how many rows went
     */
    long deleteAllByUserId(UUID userId);
}
