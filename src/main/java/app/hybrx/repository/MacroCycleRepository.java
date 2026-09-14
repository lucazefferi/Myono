package app.hybrx.repository;

import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Ogni query nomina l'atleta, come le altre quarantatré di questo pacchetto.
 *
 * <p>Non c'è nessun {@code findById} qui sopra, e non è una dimenticanza: un blocco di preparazione
 * si legge solo sapendo di chi è.
 */
public interface MacroCycleRepository extends JpaRepository<MacroCycle, UUID> {

    /** Quello in corso, se c'è. Al massimo uno: lo impone {@code uq_macro_cycles_one_active}. */
    Optional<MacroCycle> findByUserIdAndStatus(UUID userId, CycleStatus status);

    Optional<MacroCycle> findByIdAndUserId(UUID id, UUID userId);

    List<MacroCycle> findByUserIdOrderByRaceOnDesc(UUID userId);
}
