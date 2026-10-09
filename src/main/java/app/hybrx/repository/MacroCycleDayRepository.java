package app.hybrx.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.hybrx.model.MacroCycleDay;

/**
 * La settimana tipo dei piani di schede (V150). Ogni query nomina l'atleta, come le altre di questo pacchetto.
 */
public interface MacroCycleDayRepository extends JpaRepository<MacroCycleDay, UUID> {

    /** La settimana tipo di un piano, dal lunedi', e nel giorno nell'ordine in cui l'atleta ha messo le schede. */
    @Query("""
            SELECT d FROM MacroCycleDay d WHERE d.userId = :userId AND d.cycleId = :cycleId
            ORDER BY d.weekday, d.slot
            """)
    List<MacroCycleDay> week(@Param("userId") UUID userId, @Param("cycleId") UUID cycleId);

    /**
     * Se un piano di schede aperto usa questa scheda: allora la scheda non si elimina (decisione 2 dell'08/10, «una
     * scheda usata da un piano attivo non si elimina finche' non la si toglie dal piano»). Quelli chiusi no: la
     * scheda se ne va, e con lei i loro giorni.
     */
    @Query("""
            SELECT COUNT(d) > 0 FROM MacroCycleDay d, MacroCycle c
            WHERE d.userId = :userId AND d.planId = :planId AND c.userId = :userId AND c.id = d.cycleId
              AND c.status = app.hybrx.model.CycleStatus.ACTIVE
            """)
    boolean usedByAnOpenPlan(@Param("userId") UUID userId, @Param("planId") UUID planId);
}
