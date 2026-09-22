package app.hybrx.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import app.hybrx.model.AthleteInjury;

/** Gli infortuni di un atleta. L'appartenenza è dentro alla query, come ovunque qui. */
public interface AthleteInjuryRepository extends JpaRepository<AthleteInjury, UUID> {

    /** Dal più recente, con una finestra: niente si legge mai tutto. */
    List<AthleteInjury> findByUserIdOrderByStartedOnDesc(UUID userId, Pageable page);

    Optional<AthleteInjury> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Quelli ancora aperti.
     *
     * <p>È la domanda che conta davvero, e non è la stessa di «l'elenco»: il coach deve sapere cosa
     * fa male <b>adesso</b>, e leggere tutto lo storico per filtrarlo in Java sarebbe leggere
     * quindici righe per usarne una.
     */
    List<AthleteInjury> findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(UUID userId);

    long deleteByIdAndUserId(UUID id, UUID userId);
}
