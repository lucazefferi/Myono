package app.myono.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.myono.model.PlanEvent;

/**
 * Quali date prepara un piano. Ogni query nomina l'atleta, come le altre di questo pacchetto.
 */
public interface PlanEventRepository extends JpaRepository<PlanEvent, PlanEvent.Key> {

    /** Tutti i legami dell'atleta, in una query sola: la pagina dei piani li legge per tutti i piani. */
    List<PlanEvent> findByUserId(UUID userId);

    List<PlanEvent> findByUserIdAndCycleId(UUID userId, UUID cycleId);

    List<PlanEvent> findByUserIdAndEventId(UUID userId, UUID eventId);

    long countByUserIdAndCycleId(UUID userId, UUID cycleId);

    boolean existsByUserIdAndCycleIdAndEventId(UUID userId, UUID cycleId, UUID eventId);

    @Modifying
    @Query("DELETE FROM PlanEvent link WHERE link.userId = :userId AND link.cycleId = :cycleId "
            + "AND link.eventId = :eventId")
    int unlink(@Param("userId") UUID userId, @Param("cycleId") UUID cycleId,
            @Param("eventId") UUID eventId);

    /** Le date di un piano fuso passano al piano che resta: si tolgono qui, si riscrivono dopo. */
    @Modifying
    @Query("DELETE FROM PlanEvent link WHERE link.userId = :userId AND link.cycleId IN :cycleIds")
    int forgetPlans(@Param("userId") UUID userId, @Param("cycleIds") Collection<UUID> cycleIds);
}
