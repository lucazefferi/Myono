package app.koraei.repository;

import app.koraei.model.AiCall;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** The shared ledger of billed model calls, across every feature that makes one. */
public interface AiCallRepository extends JpaRepository<AiCall, UUID> {

    /**
     * How many calls this athlete has made since a given moment, whichever feature made them.
     *
     * <p>This is {@link app.koraei.service.AiBudgetGuard}'s daily cap (spec §9.9), counted from
     * stored data rather than an in-memory counter, so a restart does not hand anyone a fresh
     * allowance.
     */
    long countByUserIdAndCreatedAtAfter(UUID userId, Instant since);
}
