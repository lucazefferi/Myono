package app.myono.repository;

import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;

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

    /** Un piano accanto agli altri: l'id, e se due dure insieme le ha approvate. */
    interface BesidePlan {
        UUID getId();

        Boolean getHardBesideOk();
    }

    /**
     * I piani di questo atleta creati dopo {@code after} che mettono le loro sedute accanto agli altri allenamenti (30/11,
     * V264): quando un piano più vecchio si riscrive, i giorni che aveva e che uno di questi ha preso accanto non gli si
     * chiudono ({@code PlanCalendar.othersOf}). Sull'indice dell'atleta.
     */
    @Query("""
            SELECT c.id AS id, c.hardBesideOk AS hardBesideOk FROM MacroCycle c
            WHERE c.userId = :userId AND c.besideOthers = true AND c.createdAt > :after
            """)
    List<BesidePlan> besideOthersAfter(@Param("userId") UUID userId, @Param("after") java.time.Instant after);

    /**
     * Quanti piani di un tipo in questi stati: un piano di schede aperto per volta, in corso o in pausa (V150, V152,
     * decisione 7 dell'08/10).
     */
    long countByUserIdAndStatusInAndKind(UUID userId, java.util.Collection<CycleStatus> statuses,
            app.myono.model.PlanKind kind);

    /** Quanti piani aperti, in corso o in pausa: il tetto di {@code PlanBookService.MOST_OPEN}. */
    long countByUserIdAndStatusIn(UUID userId, java.util.Collection<CycleStatus> statuses);

    /**
     * Il piano, sotto il lucchetto della sua riga fino alla fine della transazione: la finestra mobile si allunga
     * dall'apertura della home e dalla notte, e due allungamenti insieme scriverebbero le stesse sedute due volte.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM MacroCycle c WHERE c.id = :id AND c.userId = :userId")
    Optional<MacroCycle> lockOne(@Param("id") UUID id, @Param("userId") UUID userId);

    /**
     * Il piano di schede di questo atleta la cui finestra mobile e' da allungare, se c'e': in corso, scritto fino a
     * prima di {@code horizon}, e con ancora qualcosa da scrivere. Per l'apertura della home: una query, sull'indice
     * dell'atleta.
     */
    @Query("""
            SELECT c.id FROM MacroCycle c
            WHERE c.userId = :userId AND c.kind = app.myono.model.PlanKind.SCHEDULES
              AND c.status = app.myono.model.CycleStatus.ACTIVE
              AND c.writtenThrough < :horizon AND (c.openEnded = true OR c.writtenThrough < c.raceOn)
            """)
    List<UUID> dueForTheWindow(@Param("userId") UUID userId, @Param("horizon") java.time.LocalDate horizon);

    /** Un piano di schede da allungare, per la notte: l'id e l'atleta. */
    interface DueWindow {
        UUID getId();

        UUID getUserId();
    }

    /**
     * I piani di schede da allungare, a fette in ordine di id (la notte, {@code SchedulePlanWindow}): sull'indice
     * parziale {@code idx_macro_cycles_schedule_window}.
     */
    @Query("""
            SELECT c.id AS id, c.userId AS userId FROM MacroCycle c
            WHERE c.kind = app.myono.model.PlanKind.SCHEDULES AND c.status = app.myono.model.CycleStatus.ACTIVE
              AND c.writtenThrough < :horizon AND (c.openEnded = true OR c.writtenThrough < c.raceOn)
              AND c.id > :after
            ORDER BY c.id
            """)
    List<DueWindow> dueForTheWindow(@Param("horizon") java.time.LocalDate horizon, @Param("after") UUID after,
            org.springframework.data.domain.Pageable slice);

    /**
     * Prende il lucchetto dei piani di questo atleta fino alla fine della transazione: due «Metti in calendario»
     * nello stesso istante leggerebbero tutti e due «nessun piano di schede aperto», e il secondo urterebbe l'indice
     * unico con un 500. Con il lucchetto il secondo aspetta, legge il primo e riceve la frase. Come
     * {@code AiMemoryRepository.replaceTheOne}; l'indice {@code uq_macro_cycles_one_schedule_plan} resta la garanzia.
     */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtextextended(:key, 0)) AS text)", nativeQuery = true)
    String lockThePlansOf(@Param("key") String key);
}
