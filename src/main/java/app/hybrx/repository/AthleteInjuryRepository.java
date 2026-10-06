package app.hybrx.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import app.hybrx.model.AthleteInjury;

/** Gli infortuni di un atleta. L'appartenenza è dentro alla query, come ovunque qui. */
public interface AthleteInjuryRepository extends JpaRepository<AthleteInjury, UUID> {

    /**
     * Dal più recente, con una finestra: niente si legge mai tutto. E l'id come secondo criterio:
     * due infortuni della stessa caduta hanno la stessa data, e senza un ordine fra loro uno poteva
     * passare di pagina o comparire due volte (scan, giro 3, S-173).
     */
    List<AthleteInjury> findByUserIdOrderByStartedOnDescIdDesc(UUID userId, Pageable page);

    /**
     * Quanti ne ha in tutto.
     *
     * <p>C'era un tetto di cinquanta e nessun pager: il cinquantunesimo non era raggiungibile da
     * nessuna parte dell'applicazione. <b>Un tetto senza pager è peggio della paginazione</b> —
     * non protegge chi legge, gli nasconde le righe e non glielo dice.
     */
    long countByUserId(UUID userId);

    /** Quanti ne ha ancora aperti: è il numero che il tetto dei dieci confronta. */
    long countByUserIdAndResolvedOnIsNull(UUID userId);

    Optional<AthleteInjury> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Quelli ancora aperti.
     *
     * <p>È la domanda che conta davvero, e non è la stessa di «l'elenco»: il coach deve sapere cosa
     * fa male <b>adesso</b>, e leggere tutto lo storico per filtrarlo in Java sarebbe leggere
     * quindici righe per usarne una.
     */
    List<AthleteInjury> findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(UUID userId);

    /**
     * Gli infortuni aperti con una zona (V145, lotto 3 del dolore, 06/10): il consiglio in palestra continua finché non
     * sono guariti. Al più dieci, sull'indice dell'atleta.
     */
    List<AthleteInjury> findByUserIdAndResolvedOnIsNullAndBodyAreaIsNotNull(UUID userId);

    long deleteByIdAndUserId(UUID id, UUID userId);
}
