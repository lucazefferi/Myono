package app.myono.repository;

import app.myono.model.ProgrammeFeedback;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Il feedback di un blocco: cosa l'atleta ha detto di una settimana del programma.
 *
 * <p>Si è scritto e basta fino al 25/09, quando il coach ha cominciato a leggerlo (contesto del coach,
 * passo 3): V83 lo prometteva, e la riga dice il <em>perché</em> di una correzione, che nessun calcolo
 * sa usare. La tabella non ha un {@code user_id}, il proprietario è quello del ciclo: per questo la
 * proprietà sta dentro la query, come in ogni altra lettura ({@code AProgrammesFeedbackIsReadByItsOwnerIT}).
 */
public interface ProgrammeFeedbackRepository extends JpaRepository<ProgrammeFeedback, UUID> {

    /** Quante righe al più: un blocco dura al più una ventina di settimane, e ne basta una o due a settimana. */
    int MOST_FOR_THE_COACH = 30;

    /** Il feedback del ciclo, dal più recente, solo se il ciclo è dell'atleta. */
    default List<ProgrammeFeedback> findForTheCoach(UUID userId, UUID cycleId) {
        return findForTheCoach(userId, cycleId, PageRequest.of(0, MOST_FOR_THE_COACH));
    }

    @Query("""
            SELECT f FROM ProgrammeFeedback f
            WHERE f.cycleId = :cycleId
              AND EXISTS (SELECT c FROM MacroCycle c WHERE c.id = f.cycleId AND c.userId = :userId)
            ORDER BY f.weekNumber DESC, f.createdAt DESC
            """)
    List<ProgrammeFeedback> findForTheCoach(@Param("userId") UUID userId, @Param("cycleId") UUID cycleId,
            Pageable page);
}
