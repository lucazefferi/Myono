package app.hybrx.repository;

import app.hybrx.model.AiCall;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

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
     * <p>This is {@link app.hybrx.service.AiBudgetGuard}'s daily cap (spec §9.9), counted from
     * stored data rather than an in-memory counter, so a restart does not hand anyone a fresh
     * allowance.
     *
     * <p>Four named exclusions rather than a collection - embeddings, advice, photographs, note
     * reading (S-053) - and that is a deliberate stopping point: JPQL has no portable "not like any
     * of these", and the native alternative would be a query no test in this project can see, since
     * they all mock this interface. A fifth lane is the moment to change the shape, not before.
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
              AND c.feature NOT LIKE :excludedToo
              AND c.feature NOT LIKE :excludedLast
            """)
    long countCappedFor(@Param("userId") UUID userId, @Param("since") Instant since,
            @Param("excludedPrefix") String excludedPrefix,
            @Param("alsoExcluded") String alsoExcluded,
            @Param("excludedToo") String excludedToo,
            @Param("excludedLast") String excludedLast);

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

    /** Tokens spent by everybody since the instant, null-safe: a failed call cost none. */
    @Query("""
            SELECT COALESCE(SUM(COALESCE(c.inputTokens, 0) + COALESCE(c.outputTokens, 0)), 0)
            FROM AiCall c WHERE c.createdAt > :since
            """)
    long sumTokensSince(@Param("since") Instant since);

    /**
     * Drops ledger rows older than a cut-off, in bounded slices.
     *
     * <p>The ledger is written on every billed call and, until this existed, was never pruned: the
     * table grew for the life of the deployment and the global count on the hot path grew with it.
     * Nothing reads a row older than a day — every cap is daily — so keeping months of them buys
     * only the ability to answer a billing question after the fact.
     *
     * <p>Sliced rather than one big DELETE. A single statement over a year of rows takes one long
     * transaction, a lot of WAL and a table-wide lock footprint at exactly the hour other
     * housekeeping runs; the caller loops over this instead and can stop whenever it likes.
     *
     * @param limit how many rows this call may delete at most
     * @return how many it actually deleted, so the caller knows whether to come back
     */
    @Modifying
    @Transactional
    @Query(value = """
            DELETE FROM ai_calls
            WHERE id IN (SELECT id FROM ai_calls WHERE created_at < :before LIMIT :limit)
            """, nativeQuery = true)
    int deleteOlderThan(@Param("before") Instant before, @Param("limit") int limit);

    /**
     * Writes what a call cost, once it has answered.
     *
     * <p>A second step, and it has to be: the row is created before the provider is contacted - so
     * that a provider failing on every attempt still spends the athlete's attempts - and at that
     * moment there are no tokens to write. What lands here is the {@code usage} block the provider
     * returns, plus the model that actually answered.
     *
     * <p>A targeted update rather than reading the row, changing it and saving it back. Three
     * columns on one row by primary key, on a path that runs after every model call: a
     * read-modify-write would be two statements and an entity held in the persistence context for
     * no reason.
     *
     * <p>Silent when the id is not there. The per-athlete caps count rows, not these columns; the
     * platform's token ceiling reads them when it is switched on, and sees a missed update as a
     * call that cost nothing. A failure to record what something cost must never be the reason an
     * athlete does not get their answer.
     */
    @Modifying
    @Transactional
    @Query("""
            UPDATE AiCall c
            SET c.inputTokens = :inputTokens, c.outputTokens = :outputTokens, c.model = :model
            WHERE c.id = :id
            """)
    int recordSpend(@Param("id") UUID id,
            @Param("inputTokens") Integer inputTokens,
            @Param("outputTokens") Integer outputTokens,
            @Param("model") String model);
}
