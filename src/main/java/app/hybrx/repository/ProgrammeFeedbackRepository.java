package app.hybrx.repository;

import app.hybrx.model.ProgrammeFeedback;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Il feedback si legge sempre per ciclo, e il ciclo si legge sempre per atleta: l'ownership resta
 * dentro la query che conta, una porta più in là.
 */
public interface ProgrammeFeedbackRepository extends JpaRepository<ProgrammeFeedback, UUID> {

    List<ProgrammeFeedback> findByCycleIdOrderByCreatedAtDesc(UUID cycleId);

    List<ProgrammeFeedback> findByCycleIdAndWeekNumberOrderByCreatedAtDesc(
            UUID cycleId, short weekNumber);
}
