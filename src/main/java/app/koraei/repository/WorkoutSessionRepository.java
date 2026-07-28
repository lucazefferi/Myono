package app.koraei.repository;

import app.koraei.model.WorkoutSession;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * An athlete's logged workouts.
 *
 * <p>Every finder takes the tenant id — there is deliberately no way to fetch a session by its id
 * alone. Exercise logs and set logs have no repository at all: they are reached through the
 * session, which is what makes it impossible to load one without having proved who is asking
 * (spec §7.6).
 */
public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, UUID> {

    Optional<WorkoutSession> findByIdAndUserId(UUID id, UUID userId);

    /** Newest first, so the coach can summarise recent training without seeing everyone's. */
    List<WorkoutSession> findByUserIdOrderByStartedAtDesc(UUID userId, Pageable pageable);

    /**
     * Oldest first — the only caller is the roll-off that retires the earliest workouts once an
     * athlete reaches the ceiling, so it asks for exactly as many as it needs to delete.
     */
    List<WorkoutSession> findByUserIdOrderByStartedAtAsc(UUID userId, Pageable pageable);

    long countByUserId(UUID userId);
}
