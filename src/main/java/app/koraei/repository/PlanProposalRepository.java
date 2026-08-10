package app.koraei.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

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
     * <p>Used before writing a new one and after one is accepted or discarded. The sessions go with
     * it through the cascade, so there is no second statement anybody can forget.
     */
    void deleteByUserId(UUID userId);
}
