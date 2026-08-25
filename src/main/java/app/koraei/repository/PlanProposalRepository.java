package app.koraei.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.model.PlanProposal;

/**
 * The one week of training currently being proposed to an athlete, if any.
 *
 * <p>Every finder takes the tenant id (spec §7.6). There is no lookup by proposal id alone, and
 * there is no need for one either: an athlete has at most one proposal, so the athlete <em>is</em>
 * the key.
 */
public interface PlanProposalRepository extends JpaRepository<PlanProposal, UUID> {

    Optional<PlanProposal> findByUserId(UUID userId);

    /**
     * Clears whatever was being proposed.
     *
     * <p>Used after one is accepted or discarded. The sessions go with it through the cascade, so
     * there is no second statement anybody can forget.
     */
    void deleteByUserId(UUID userId);

    /**
     * Atomically replaces the current proposal after an external AI call has completed.
     *
     * <p>The network wait deliberately happens outside a database transaction, but replacing the
     * durable result is still one database operation from the application's point of view. If the
     * new proposal cannot be saved, the deletion of the old one rolls back with it.
     */
    @Transactional
    default void replaceForUser(UUID userId, PlanProposal proposal) {
        deleteByUserId(userId);
        flush();
        save(proposal);
    }
}
