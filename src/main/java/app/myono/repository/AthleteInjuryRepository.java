package app.myono.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import app.myono.model.AthleteInjury;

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

    long deleteByIdAndUserId(UUID id, UUID userId);

    /**
     * Scrive la lettura di ogni quanti giorni chiedere com'è adesso (16/11, V236), con la natura (V266) e il posto sul corpo
     * (23/12, V300), sulla riga di quell'atleta: colonne che il salvataggio dell'infortunio non scrive, e una query sua, così
     * una lettura in sottofondo non riscrive il nome appena cambiato dalla pagina.
     *
     * @return quante righe ha scritto: zero se l'infortunio non c'è più o non è suo
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE athlete_injuries SET check_every_days = :days, nature = :nature, read_place = :place, read_side = :side,
                   check_read_of = :readOf
            WHERE id = :id AND user_id = :userId
            """, nativeQuery = true)
    int writeCheckInterval(@org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("days") Short days,
            @org.springframework.data.repository.query.Param("nature") String nature,
            @org.springframework.data.repository.query.Param("place") String place,
            @org.springframework.data.repository.query.Param("side") String side,
            @org.springframework.data.repository.query.Param("readOf") String readOf);

    /**
     * «Ci convivo, mi alleno normalmente» (30/11, V268, DA-FARE §115 F): solo un infortunio aperto dell'atleta.
     *
     * @return quante righe ha scritto: zero se non c'è, non è aperto o non è suo
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE athlete_injuries SET lives_with = true WHERE id = :id AND user_id = :userId AND resolved_on IS NULL
            """, nativeQuery = true)
    int markLivesWith(@org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("userId") UUID userId);
}
