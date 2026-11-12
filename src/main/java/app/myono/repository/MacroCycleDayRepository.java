package app.myono.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.myono.model.MacroCycleDay;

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
     * Se un piano aperto (in corso o in pausa) usa questa scheda: allora la scheda non si elimina (decisione 2 dell'08/10, «una
     * scheda usata da un piano attivo non si elimina finche' non la si toglie dal piano»). Quelli chiusi no: la
     * scheda se ne va, e con lei i loro giorni. Dal 02/11 anche un piano scritto da Hybrx che usa le schede dell'atleta
     * (V193, {@code macro_cycle_cards}): due {@code EXISTS}, una query.
     */
    @Query(value = """
            SELECT EXISTS (
                     SELECT 1 FROM macro_cycle_days d JOIN macro_cycles c ON c.user_id = d.user_id AND c.id = d.cycle_id
                     WHERE d.user_id = :userId AND d.plan_id = :planId AND c.status IN ('ACTIVE', 'PAUSED'))
                OR EXISTS (
                     SELECT 1 FROM macro_cycle_cards k JOIN macro_cycles c ON c.user_id = k.user_id AND c.id = k.cycle_id
                     WHERE k.user_id = :userId AND k.plan_id = :planId AND c.status IN ('ACTIVE', 'PAUSED'))
            """, nativeQuery = true)
    boolean usedByAnOpenPlan(@Param("userId") UUID userId, @Param("planId") UUID planId);

    /** I piani di schede in corso che usano questa scheda: quelli da riscrivere quando la scheda cambia. */
    @Query("""
            SELECT DISTINCT d.cycleId FROM MacroCycleDay d, MacroCycle c
            WHERE d.userId = :userId AND d.planId = :planId AND c.userId = :userId AND c.id = d.cycleId
              AND c.status = app.myono.model.CycleStatus.ACTIVE
            """)
    List<UUID> openPlansUsing(@Param("userId") UUID userId, @Param("planId") UUID planId);

    /**
     * Toglie la settimana tipo di un piano, subito e non al commit: «Modifica il piano» scrive la nuova nella stessa
     * transazione, e Hibernate scriverebbe le righe nuove prima di cancellare le vecchie, contro i vincoli unici.
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("DELETE FROM MacroCycleDay d WHERE d.userId = :userId AND d.cycleId = :cycleId")
    int forgetTheWeek(@Param("userId") UUID userId, @Param("cycleId") UUID cycleId);
}
