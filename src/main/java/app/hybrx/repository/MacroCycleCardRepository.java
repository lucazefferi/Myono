package app.hybrx.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.hybrx.model.MacroCycleCard;

/** Le schede di palestra di un piano scritto da Hybrx (V193). Ogni query nomina l'atleta, come le altre di questo pacchetto. */
public interface MacroCycleCardRepository extends JpaRepository<MacroCycleCard, UUID> {

    /** Le schede di un piano, nell'ordine in cui l'atleta le ha spuntate: la settimana A prende le prime. */
    @Query("""
            SELECT k FROM MacroCycleCard k WHERE k.userId = :userId AND k.cycleId = :cycleId
            ORDER BY k.position
            """)
    List<MacroCycleCard> ofPlan(@Param("userId") UUID userId, @Param("cycleId") UUID cycleId);
}
