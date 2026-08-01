package app.koraei.repository;

import app.koraei.model.AiCall;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The shared ledger of billed model calls, across every feature that makes one. */
public interface AiCallRepository extends JpaRepository<AiCall, UUID> {

    /**
     * How many calls this athlete has made since a given moment, whichever feature made them.
     *
     * <p>Every billed call is in here, embeddings included, so this is the honest total spend and
     * what the metrics should report.
     */
    long countByUserIdAndCreatedAtAfter(UUID userId, Instant since);

    /**
     * The same count, minus the calls that do not consume the athlete's daily allowance.
     *
     * <p>This is {@link app.koraei.service.AiBudgetGuard}'s daily cap (spec §9.9), counted from
     * stored data rather than an in-memory counter, so a restart does not hand anyone a fresh
     * allowance.
     *
     * <p>The exclusion is a prefix, not a list, because it has to keep working when a feature is
     * added: anything tagged {@code embed:*} is an embedding — a hundredth of the price of a
     * completion and an integral part of one interaction, never an interaction of its own. Counting
     * one against the cap would halve an athlete's useful allowance to control 0.2% of the bill.
     * They are still written to the ledger, so nothing is invisible.
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.userId = :userId AND c.createdAt > :since
              AND c.feature NOT LIKE :excludedPrefix
              AND c.feature NOT LIKE :alsoExcluded
            """)
    long countCappedFor(@Param("userId") UUID userId, @Param("since") Instant since,
            @Param("excludedPrefix") String excludedPrefix,
            @Param("alsoExcluded") String alsoExcluded);

    /**
     * Calls of one kind, for a budget of its own.
     *
     * <p>The mirror image of the query above: that one counts what the athlete's allowance pays
     * for, this one counts what a separate allowance pays for. Written as a prefix for the same
     * reason — a sixth dashboard box must not need a new query.
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.userId = :userId AND c.createdAt > :since AND c.feature LIKE :prefix
            """)
    long countWithPrefixFor(@Param("userId") UUID userId, @Param("since") Instant since,
            @Param("prefix") String prefix);

    /**
     * The same count across every athlete, for the platform-wide ceiling.
     *
     * <p>The one query in this application that is deliberately not scoped to a tenant, because the
     * question it answers is about the whole deployment's spending rather than one person's. It
     * returns a number and nothing else — no ids, no rows — so it cannot leak anything about who
     * spent it.
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.createdAt > :since AND c.feature NOT LIKE :excludedPrefix
            """)
    long countCappedAcrossAllUsers(@Param("since") Instant since,
            @Param("excludedPrefix") String excludedPrefix);
}
