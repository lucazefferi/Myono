package app.myono.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import app.myono.model.AthleteEvent;

/**
 * Gli eventi di un atleta, e soltanto i suoi.
 *
 * <p>La proprietà è dentro l'interrogazione — {@code ...AndUserId(...)} — come per ogni altra cosa in
 * questo pacchetto (spec §7.6). Non c'è nessun metodo che legga un evento per solo id: uno di quelli
 * è tutto ciò che serve perché la gara di un altro atleta finisca nel prompt di questo.
 */
public interface AthleteEventRepository extends JpaRepository<AthleteEvent, UUID> {

    /**
     * Quelli in una finestra attorno a oggi, in ordine di data.
     *
     * <p>L'unica lettura che esiste, e la usano sia la home sia il prompt del coach. Non c'e' un
     * "tutti": una lista che cresce per sempre e' una lista che nessuno guarda, e una data che non
     * cambia piu' niente non deve stare ne' sulla pagina ne' nel prompt.
     */
    List<AthleteEvent> findByUserIdAndEventOnBetweenOrderByEventOnAsc(
            UUID userId, LocalDate from, LocalDate to);

    /**
     * Lo storico: quelle passate che possono avere un risultato, <b>dalla più recente</b>.
     *
     * <p>Una lettura sua, e non la finestra qui sopra, perché le due domande sono diverse: quella
     * dice <i>cosa arriva</i> e sessanta giorni indietro sono abbastanza, questa dice <i>cosa hai
     * fatto</i> e una gara di un anno fa è esattamente ciò che si cerca su uno storico. Con quella
     * finestra la pagina «Storico gare e test» non mostrava niente di più vecchio di due mesi, e
     * non era una scelta: era la query della home usata per un'altra domanda.
     *
     * <p>Paginata, perché una lista che cresce per sempre è una pagina che un giorno non si apre. E
     * con l'id come secondo criterio, perché due gare nello stesso giorno sono pari merito sulla data
     * (scan, giro 3, S-173).
     */
    List<AthleteEvent> findByUserIdAndEventOnLessThanAndKindInOrderByEventOnDescIdDesc(
            UUID userId, LocalDate today, java.util.Collection<app.myono.model.EventKind> kinds,
            org.springframework.data.domain.Pageable page);

    /** Quante sono in tutto: è il numero che dice se esiste una pagina dopo. */
    long countByUserIdAndEventOnLessThanAndKindIn(
            UUID userId, LocalDate today, java.util.Collection<app.myono.model.EventKind> kinds);

    /**
     * Quelle che un piano prepara, per id: la pagina dei piani legge i legami di tutti i piani e poi le
     * date in una query sola. Gli id li limita chi li ha scritti ({@code PlanBookService}).
     */
    List<AthleteEvent> findByUserIdAndIdIn(UUID userId, java.util.Collection<UUID> ids);

    /** Per cancellarne uno: l'id da solo non basta mai. */
    Optional<AthleteEvent> findByIdAndUserId(UUID id, UUID userId);

    /**
     * La corsa che l'atleta sceglie per una gara nel foglio del risultato: un'attività, o null per «nessuna».
     * Scrive le sole due colonne della scelta (V133), e solo sulla riga dell'atleta: una {@code UPDATE} e non
     * un salvataggio dell'entità, perché correggere la gara nello stesso istante non rimetta la corsa di prima.
     * Che l'attività sia sua e di quel giorno lo guarda prima {@code RaceRuns.choose}.
     *
     * @return quante righe ha scritto: zero quando la gara non è dell'atleta
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE athlete_events SET activity_id = :activityId, activity_chosen = TRUE
             WHERE id = :eventId AND user_id = :userId
            """, nativeQuery = true)
    int chooseRun(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("eventId") UUID eventId,
            @org.springframework.data.repository.query.Param("activityId") UUID activityId);

    /**
     * Una data «Test» dell'atleta da {@code from} in poi e ancora senza risultato: quella che si può sostituire con una seduta
     * normale (07/11, PlanCalendar#replaceTests). Un test fatto, o passato, resta com'è.
     */
    @org.springframework.data.jpa.repository.Query("SELECT e FROM AthleteEvent e WHERE e.userId = :userId AND e.id = :id "
            + "AND e.kind = app.myono.model.EventKind.TEST AND e.eventOn >= :from "
            + "AND NOT EXISTS (SELECT r.id FROM AthleteResult r WHERE r.eventId = e.id)")
    Optional<AthleteEvent> openTest(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("from") LocalDate from);

    /**
     * Le date che se ne andrebbero con un piano, se l'atleta lo chiede eliminandolo (05/11): legate a quel piano e a nessun altro,
     * da {@code from} in poi, e senza un risultato. Una gara già corsa o un test con il suo risultato restano nello storico; una
     * data che prepara anche un altro piano resta per lui.
     */
    @org.springframework.data.jpa.repository.Query("SELECT e FROM AthleteEvent e WHERE e.userId = :userId "
            + "AND e.eventOn >= :from "
            + "AND e.id IN (SELECT l.eventId FROM PlanEvent l WHERE l.userId = :userId AND l.cycleId = :planId) "
            + "AND NOT EXISTS (SELECT o.eventId FROM PlanEvent o WHERE o.userId = :userId AND o.eventId = e.id "
            + "AND o.cycleId <> :planId) "
            + "AND NOT EXISTS (SELECT r.id FROM AthleteResult r WHERE r.eventId = e.id) ORDER BY e.eventOn")
    List<AthleteEvent> goingWithThePlan(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("planId") UUID planId,
            @org.springframework.data.repository.query.Param("from") LocalDate from);

    /**
     * Toglie le date «Test» di un piano da {@code from} in poi che non hanno un risultato ({@code PlanTests}): il piano le
     * riscrive con le sue settimane, o è chiuso. Il legame se ne va con la data (V128, {@code ON DELETE CASCADE}).
     */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("DELETE FROM AthleteEvent e WHERE e.userId = :userId "
            + "AND e.kind = app.myono.model.EventKind.TEST AND e.eventOn >= :from "
            + "AND e.id IN (SELECT l.eventId FROM PlanEvent l WHERE l.userId = :userId AND l.cycleId = :planId) "
            + "AND NOT EXISTS (SELECT r.id FROM AthleteResult r WHERE r.eventId = e.id)")
    int forgetPlanTestsFrom(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("planId") UUID planId,
            @org.springframework.data.repository.query.Param("from") LocalDate from);

    /**
     * Le date «Test» di un piano da {@code from} in poi e senza risultato: quelle che {@link #forgetPlanTestsFrom} toglie.
     * Per la riscrittura che tiene i test spostati a mano dall'atleta (30/11, {@code PlanTests.mark}).
     */
    @org.springframework.data.jpa.repository.Query("SELECT e FROM AthleteEvent e WHERE e.userId = :userId "
            + "AND e.kind = app.myono.model.EventKind.TEST AND e.eventOn >= :from "
            + "AND e.id IN (SELECT l.eventId FROM PlanEvent l WHERE l.userId = :userId AND l.cycleId = :planId) "
            + "AND NOT EXISTS (SELECT r.id FROM AthleteResult r WHERE r.eventId = e.id)")
    List<AthleteEvent> planTestsOpenFrom(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("planId") UUID planId,
            @org.springframework.data.repository.query.Param("from") LocalDate from);

    /**
     * Le date «Test» di un piano che ci sono già state: prima di {@code from}, o con un risultato. Riscrivere il piano da oggi
     * non rimette il test nella loro settimana ({@code PlanWriter.Spec#tested}, 03/11): «Applica» sotto la proposta del passo
     * nuovo riscrive il giorno dopo il test.
     */
    @org.springframework.data.jpa.repository.Query("SELECT e FROM AthleteEvent e WHERE e.userId = :userId "
            + "AND e.kind = app.myono.model.EventKind.TEST "
            + "AND e.id IN (SELECT l.eventId FROM PlanEvent l WHERE l.userId = :userId AND l.cycleId = :planId) "
            + "AND (e.eventOn < :from OR EXISTS (SELECT r.id FROM AthleteResult r WHERE r.eventId = e.id))")
    List<AthleteEvent> planTestsBehind(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("planId") UUID planId,
            @org.springframework.data.repository.query.Param("from") LocalDate from);

    /**
     * Le date «Test» e «Gara» da {@code from} (compreso) a {@code to} (escluso) che non sono legate a questo piano: per il
     * piano che scrive le sue settimane quei giorni sono occupati (05/11, Luca: «non esiste che nel calendario lui mi metta allo
     * stesso giorno un allenamento e un test»). Il giorno {@code to}, la gara del piano, resta fuori: è il suo.
     */
    @org.springframework.data.jpa.repository.Query("SELECT e FROM AthleteEvent e WHERE e.userId = :userId "
            + "AND e.kind IN (app.myono.model.EventKind.TEST, app.myono.model.EventKind.RACE) "
            + "AND e.eventOn >= :from AND e.eventOn < :to "
            + "AND e.id NOT IN (SELECT l.eventId FROM PlanEvent l WHERE l.userId = :userId AND l.cycleId = :planId) "
            + "ORDER BY e.eventOn ASC, e.id ASC")
    List<AthleteEvent> testsAndRacesOutsidePlan(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("planId") UUID planId,
            @org.springframework.data.repository.query.Param("from") LocalDate from,
            @org.springframework.data.repository.query.Param("to") LocalDate to);
}
