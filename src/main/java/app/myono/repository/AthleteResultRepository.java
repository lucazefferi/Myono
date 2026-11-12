package app.myono.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.myono.model.AthleteEvent;
import app.myono.model.AthleteResult;

/**
 * I risultati di un atleta. Come ogni repository qui, l'appartenenza sta dentro alla query.
 */
public interface AthleteResultRepository extends JpaRepository<AthleteResult, UUID> {

    /** Il risultato di una data segnata, se è già stato registrato. */
    Optional<AthleteResult> findByEventIdAndUserId(UUID eventId, UUID userId);

    /** Un risultato dell'atleta, per la risposta alla proposta del passo dal test (03/11): l'atleta nella query. */
    Optional<AthleteResult> findByIdAndUserId(UUID id, UUID userId);

    /**
     * La riga del risultato di una gara, creata vuota se non c'è ancora, <b>una volta sola</b> anche con
     * due salvataggi nello stesso istante.
     *
     * <p>Era «c'è già? se no ne creo una»: premuto due volte «Salva com'è andata» su una gara senza
     * risultato, le due richieste leggevano tutte e due «non c'è», e il secondo {@code INSERT} urtava
     * {@code uq_athlete_results_event}: una pagina d'errore sopra a un salvataggio riuscito (taglio 8,
     * D10, 27/09). Adesso decide il database: la seconda aspetta la prima sul vincolo, non scrive niente,
     * e poi legge la riga che la prima ha scritto. Chi la chiama ha già controllato che la gara sia
     * dell'atleta; i numeri li scrive dopo, sulla riga letta.
     *
     * @param sport il nome dell'enum, o null
     * @return le righe scritte: 1, o 0 se c'era già
     */
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
            INSERT INTO athlete_results (id, user_id, event_id, happened_on, sport, created_at)
            VALUES (:id, :userId, :eventId, :happenedOn, :sport, now())
            ON CONFLICT (event_id) DO NOTHING
            """, nativeQuery = true)
    int claim(@Param("id") UUID id, @Param("userId") UUID userId, @Param("eventId") UUID eventId,
            @Param("happenedOn") LocalDate happenedOn, @Param("sport") String sport);

    /**
     * I risultati già registrati fra le date segnate che una pagina sta per disegnare.
     *
     * <p><b>Una query per la pagina, non una per riga.</b> È la forma che arriva in produzione
     * sembrando a posto e muore alla centesima riga, ed è scritta come prima regola di
     * {@code CLAUDE.md}. L'elenco di id è quello delle gare già lette: poche decine, mai illimitato.
     */
    List<AthleteResult> findByUserIdAndEventIdIn(UUID userId, java.util.Collection<UUID> eventIds);

    /**
     * Le date segnate che sono finite e di cui manca il risultato.
     *
     * <p><b>Una query sola, sulla pagina più aperta dell'applicazione.</b> Il giro ovvio — leggo le
     * date passate, poi per ognuna chiedo se ha un risultato — è una query per riga, cioè la forma
     * che arriva in produzione sembrando a posto. Qui è un {@code LEFT JOIN} che non trova niente,
     * su due indici: {@code (user_id, event_on)} per la finestra di giorni e
     * {@code athlete_results(event_id)} per l'assenza.
     *
     * <p><b>E la finestra si chiude.</b> Un avviso «registra il risultato» che resta lì per sempre
     * diventa arredamento, e dopo il terzo invito nessuno lo legge più: {@code from} è oggi meno
     * tre giorni. Quello che non viene registrato entro allora resta nello storico come una gara
     * senza tempo, che è la verità.
     *
     * <p>L'ora della fine non è in questa query ma in {@link AthleteEvent#endsAt()}: il giorno lo
     * filtra il database, perché è quello che l'indice sa fare, e l'orario lo decide Java, perché
     * è un conto fra una data, un'ora e dei minuti. Al massimo tornano quattro righe da scartare.
     */
    @Query("""
            SELECT e FROM AthleteEvent e
            WHERE e.userId = :userId
              AND e.eventOn BETWEEN :from AND :today
              AND e.kind IN (app.myono.model.EventKind.RACE, app.myono.model.EventKind.TEST)
              AND NOT EXISTS (
                  SELECT 1 FROM AthleteResult r WHERE r.eventId = e.id)
            ORDER BY e.eventOn DESC
            """)
    List<AthleteEvent> finishedWithoutAResult(@Param("userId") UUID userId,
            @Param("from") LocalDate from, @Param("today") LocalDate today);

    /**
     * I risultati dei test dell'atleta da {@code from} in poi, il più recente per primo (03/11, la proposta del passo dal
     * test): pochi, una finestra di settimane.
     */
    @Query("""
            SELECT r FROM AthleteResult r WHERE r.userId = :userId AND r.happenedOn >= :from
              AND r.eventId IN (SELECT e.id FROM AthleteEvent e WHERE e.userId = :userId
                                AND e.kind = app.myono.model.EventKind.TEST)
            ORDER BY r.happenedOn DESC, r.createdAt DESC
            """)
    List<AthleteResult> testsSince(@Param("userId") UUID userId, @Param("from") java.time.LocalDate from);

    /**
     * I risultati con un tempo e una distanza di corsa da {@code from} in poi, test e gare (07/11, la condizione nuova): il
     * passo di riferimento con cui si legge quanto è stata dura una corsa. Pochi, una finestra di mesi.
     */
    @Query("""
            SELECT r FROM AthleteResult r WHERE r.userId = :userId AND r.happenedOn >= :from
              AND r.sport IN (app.myono.model.SportType.RUNNING, app.myono.model.SportType.TRAIL)
              AND r.durationSeconds IS NOT NULL AND r.distanceMetres IS NOT NULL
            ORDER BY r.happenedOn DESC, r.createdAt DESC
            """)
    List<AthleteResult> timedRunsSince(@Param("userId") UUID userId, @Param("from") java.time.LocalDate from);
}
