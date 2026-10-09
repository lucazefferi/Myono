package app.hybrx.repository;

import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Ogni query nomina l'atleta, come le altre quarantatré di questo pacchetto.
 *
 * <p>Non c'è nessun {@code findById} qui sopra, e non è una dimenticanza: un blocco di preparazione
 * si legge solo sapendo di chi è.
 */
public interface MacroCycleRepository extends JpaRepository<MacroCycle, UUID> {

    /**
     * Il blocco verso una gara, quello che il generatore conta in Java. Al massimo uno aperto: lo
     * impone {@code uq_macro_cycles_one_active_race} (V128). I piani aperti senza gara possono essere
     * più d'uno, e li legge {@link #findByUserIdAndStatusOrderByRaceOnAsc}.
     */
    Optional<MacroCycle> findByUserIdAndStatusAndGoalIsNotNull(UUID userId, CycleStatus status);

    /** I piani in un certo stato, dal più vicino a finire. */
    List<MacroCycle> findByUserIdAndStatusOrderByRaceOnAsc(UUID userId, CycleStatus status);

    long countByUserIdAndStatus(UUID userId, CycleStatus status);

    Optional<MacroCycle> findByIdAndUserId(UUID id, UUID userId);

    List<MacroCycle> findByUserIdOrderByRaceOnDesc(UUID userId);

    /** Quanti piani di un tipo in uno stato: un piano di schede aperto per volta (V150, decisione 7 dell'08/10). */
    long countByUserIdAndStatusAndKind(UUID userId, CycleStatus status, app.hybrx.model.PlanKind kind);

    /**
     * Prende il lucchetto dei piani di questo atleta fino alla fine della transazione: due «Metti in calendario»
     * nello stesso istante leggerebbero tutti e due «nessun piano di schede aperto», e il secondo urterebbe l'indice
     * unico con un 500. Con il lucchetto il secondo aspetta, legge il primo e riceve la frase. Come
     * {@code AiMemoryRepository.replaceTheOne}; l'indice {@code uq_macro_cycles_one_schedule_plan} resta la garanzia.
     */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtextextended(:key, 0)) AS text)", nativeQuery = true)
    String lockThePlansOf(@Param("key") String key);
}
