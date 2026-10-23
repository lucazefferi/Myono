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
     * How many calls this athlete has made since a given moment, minus the calls that do not
     * consume the athlete's daily allowance.
     *
     * <p>This is {@link app.hybrx.service.AiBudgetGuard}'s daily cap (spec §9.9), counted from
     * stored data rather than an in-memory counter, so a restart does not hand anyone a fresh
     * allowance.
     *
     * <p><b>The athlete's questions are the rows that name no lane.</b> Every lane - embeddings,
     * advice, photographs, note reading, service work - is a prefix ending in a colon, and
     * {@code AiBudgetGuard.recordCall} refuses a colon anywhere else, so "no colon" is exactly "one
     * of the twenty-five". It used to be four named exclusions, one parameter each, with the note
     * that a fifth lane would be the moment to change the shape: the service lane was the fifth
     * (scan S-113), and this is the shape. A new lane needs no new query, and a lane forgotten in a
     * list can no longer end up among the questions.
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.userId = :userId AND c.createdAt > :since AND c.feature NOT LIKE '%:%'
            """)
    long countCappedFor(@Param("userId") UUID userId, @Param("since") Instant since);

    /**
     * The athlete's questions, comments and tokens since the instant, in one statement: the three numbers of the bar
     * «Uso di oggi», which is on every page. The same conditions as {@link #countCappedFor}, {@link #countWithPrefixFor}
     * and {@link #sumTokensFor}, on the same index.
     */
    @Query("""
            SELECT new app.hybrx.repository.AthleteAiSpend(
                       COALESCE(SUM(CASE WHEN c.feature NOT LIKE '%:%' THEN 1 ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN c.feature LIKE :advicePrefix THEN 1 ELSE 0 END), 0),
                       COALESCE(SUM(COALESCE(c.inputTokens, 0) + COALESCE(c.outputTokens, 0)), 0))
            FROM AiCall c WHERE c.userId = :userId AND c.createdAt > :since
            """)
    AthleteAiSpend spentFor(@Param("userId") UUID userId, @Param("since") Instant since,
            @Param("advicePrefix") String advicePrefix);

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
     *
     * <p>Two lanes stay out, embeddings and the second check of an answer: both are parts of an
     * answer already counted, not calls of their own ({@code AiBudgetGuard.CHECK_PREFIX}).
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.createdAt > :since AND c.feature NOT LIKE :excludedPrefix
              AND c.feature NOT LIKE :alsoExcluded
            """)
    long countCappedAcrossAllUsers(@Param("since") Instant since,
            @Param("excludedPrefix") String excludedPrefix, @Param("alsoExcluded") String alsoExcluded);

    /**
     * Calls of one kind by everybody, for a share of the platform ceiling: the service lane may take
     * at most a part of it, so the night can never spend the day (scan S-007).
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.createdAt > :since AND c.feature LIKE :prefix
            """)
    long countWithPrefixAcrossAllUsers(@Param("since") Instant since, @Param("prefix") String prefix);

    /**
     * What the calls cost per model, since the start of a month, with the part since the start of a
     * day apart: tokens in (the cached ones included), of which cached, and out.
     *
     * <p>For the menu of the accounts in {@code AI_CONTEXT_ACCOUNTS} (04/10, Luca: «un conteggio nel menu
     * laterale di token giornalieri spesi e token mensili spesi»). One query for the two periods - the
     * day is inside the month - on the {@code (user_id, created_at)} index. A failed call wrote no
     * tokens and adds nothing.
     */
    interface ModelSpend {
        String getModel();

        Long getTodayInput();

        Long getTodayCached();

        Long getTodayOutput();

        Long getMonthInput();

        Long getMonthCached();

        Long getMonthOutput();
    }

    /** {@link ModelSpend} for one athlete's calls. */
    @Query("""
            SELECT c.model AS model,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.inputTokens END), 0) AS todayInput,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.cachedInputTokens END), 0) AS todayCached,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.outputTokens END), 0) AS todayOutput,
                   COALESCE(SUM(c.inputTokens), 0) AS monthInput,
                   COALESCE(SUM(c.cachedInputTokens), 0) AS monthCached,
                   COALESCE(SUM(c.outputTokens), 0) AS monthOutput
            FROM AiCall c
            WHERE c.userId = :userId AND c.createdAt >= :month
            GROUP BY c.model
            """)
    java.util.List<ModelSpend> spendByModelFor(@Param("userId") UUID userId, @Param("month") Instant month,
            @Param("day") Instant day);

    /**
     * {@link ModelSpend} for everybody's calls: what the deployment as a whole is spending, which is
     * what ends up on the bill. Like {@link #countCappedAcrossAllUsers} it is not scoped to a tenant on
     * purpose, and returns sums per model and nothing else - no ids, no rows.
     */
    @Query("""
            SELECT c.model AS model,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.inputTokens END), 0) AS todayInput,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.cachedInputTokens END), 0) AS todayCached,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.outputTokens END), 0) AS todayOutput,
                   COALESCE(SUM(c.inputTokens), 0) AS monthInput,
                   COALESCE(SUM(c.cachedInputTokens), 0) AS monthCached,
                   COALESCE(SUM(c.outputTokens), 0) AS monthOutput
            FROM AiCall c
            WHERE c.createdAt >= :month
            GROUP BY c.model
            """)
    java.util.List<ModelSpend> spendByModelAcrossAllUsers(@Param("month") Instant month,
            @Param("day") Instant day);

    /** Tokens spent by everybody since the instant, null-safe: a failed call cost none. */
    @Query("""
            SELECT COALESCE(SUM(COALESCE(c.inputTokens, 0) + COALESCE(c.outputTokens, 0)), 0)
            FROM AiCall c WHERE c.createdAt > :since
            """)
    long sumTokensSince(@Param("since") Instant since);

    /**
     * Tokens one athlete has spent since the instant, every lane included: the athlete's own token
     * ceiling (S-251). On the {@code (user_id, created_at)} index, like {@link #countCappedFor}.
     */
    @Query("""
            SELECT COALESCE(SUM(COALESCE(c.inputTokens, 0) + COALESCE(c.outputTokens, 0)), 0)
            FROM AiCall c WHERE c.userId = :userId AND c.createdAt > :since
            """)
    long sumTokensFor(@Param("userId") UUID userId, @Param("since") Instant since);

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
     * returns - with the part of the input the provider had cached (V117) - plus the model that
     * actually answered.
     *
     * <p>A targeted update rather than reading the row, changing it and saving it back. Four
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
            SET c.inputTokens = :inputTokens, c.outputTokens = :outputTokens,
                c.cachedInputTokens = :cachedInputTokens, c.model = :model
            WHERE c.id = :id
            """)
    int recordSpend(@Param("id") UUID id,
            @Param("inputTokens") Integer inputTokens,
            @Param("outputTokens") Integer outputTokens,
            @Param("cachedInputTokens") Integer cachedInputTokens,
            @Param("model") String model);
}
