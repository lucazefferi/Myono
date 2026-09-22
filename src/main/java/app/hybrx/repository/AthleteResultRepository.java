package app.hybrx.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.hybrx.model.AthleteEvent;
import app.hybrx.model.AthleteResult;

/**
 * I risultati di un atleta. Come ogni repository qui, l'appartenenza sta dentro alla query.
 */
public interface AthleteResultRepository extends JpaRepository<AthleteResult, UUID> {

    /** Lo storico, dal più recente. Con una finestra: non si legge mai tutto. */
    List<AthleteResult> findByUserIdOrderByHappenedOnDesc(UUID userId, Pageable page);

    Optional<AthleteResult> findByIdAndUserId(UUID id, UUID userId);

    /** Il risultato di una data segnata, se è già stato registrato. */
    Optional<AthleteResult> findByEventIdAndUserId(UUID eventId, UUID userId);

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
              AND e.kind IN (app.hybrx.model.EventKind.RACE, app.hybrx.model.EventKind.TEST)
              AND NOT EXISTS (
                  SELECT 1 FROM AthleteResult r WHERE r.eventId = e.id)
            ORDER BY e.eventOn DESC
            """)
    List<AthleteEvent> finishedWithoutAResult(@Param("userId") UUID userId,
            @Param("from") LocalDate from, @Param("today") LocalDate today);
}
