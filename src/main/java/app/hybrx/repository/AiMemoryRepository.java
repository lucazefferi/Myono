package app.hybrx.repository;

import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;

/**
 * The coach's long-term memory of one athlete (spec §6.4).
 *
 * <p>Each memory is a short sentence — "tends to fade after 60 minutes on long runs" — stored
 * alongside an <b>embedding</b>: a list of 1,536 numbers that positions the sentence by meaning.
 * Sentences about similar things end up close together, which is how the coach can find "what do I
 * know about this athlete's endurance?" without anyone having written the word "endurance".
 *
 * <p>Written with plain JDBC because the {@code vector} column type is a pgvector extension that
 * JPA does not model. The similarity operator {@code <=>} is cosine distance: smaller means closer
 * in meaning.
 *
 * <p><b>Every query filters by user id first.</b> A vector search without that filter would happily
 * return another athlete's medical notes because they happen to be phrased similarly — the exact
 * failure this project cannot afford (spec §7.6).
 */
@Repository
public class AiMemoryRepository {

    private final JdbcTemplate jdbc;

    public AiMemoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Stores one memory.
     *
     * @param embedding the sentence's vector, which must have exactly the 1,536 dimensions the
     *                  column declares
     */
    public void save(UUID id, UUID userId, String content, float[] embedding, MemorySource source) {
        jdbc.update("""
                INSERT INTO ai_memory (id, user_id, content, embedding, source)
                VALUES (?, ?, ?, ?::vector, ?)
                """, id, userId, content, toVectorLiteral(embedding), source.name());
    }

    /**
     * Finds the memories closest in meaning to a question.
     *
     * @param queryEmbedding      the question, embedded with the same model as the stored memories
     * @param maxDistance         reject anything further than this; cosine distance, so 0 is
     *                            identical and 1 is unrelated
     * @param limit               how many to return
     * @return the closest memories, nearest first, for this athlete only
     */
    public List<MemoryEntry> findSimilar(UUID userId, float[] queryEmbedding, double maxDistance, int limit) {
        String vector = toVectorLiteral(queryEmbedding);
        // Solo le note aperte: una nota chiusa e' una cosa che era vera, e ricordare al coach un
        // fastidio passato e' esattamente il difetto per cui si e' potuta chiudere.
        return jdbc.query("""
                SELECT id, content, source, created_at, updated_at, resolved_at,
                       embedding <=> ?::vector AS distance
                FROM ai_memory
                WHERE user_id = ?
                  AND resolved_at IS NULL
                  AND embedding <=> ?::vector <= ?
                ORDER BY distance
                LIMIT ?
                """,
                AiMemoryRepository::mapEntry,
                vector, userId, vector, maxDistance, limit);
    }

    /**
     * Everything the coach remembers about an athlete, newest first, for the memory page (RF-11).
     *
     * <p>Closed notes included, and on purpose: the page is the athlete's own record and a niggle
     * that passed is part of it. The page marks them; the prompt is what filters them out.
     */
    public List<MemoryEntry> findAll(UUID userId, int limit) {
        return jdbc.query("""
                SELECT id, content, source, created_at, updated_at, resolved_at
                FROM ai_memory
                WHERE user_id = ?
                ORDER BY resolved_at IS NOT NULL, created_at DESC
                LIMIT ?
                """,
                AiMemoryRepository::mapEntry, userId, limit);
    }

    /** The open ones only: what still binds a recommendation, newest first. */
    public List<MemoryEntry> findOpen(UUID userId, int limit) {
        return jdbc.query("""
                SELECT id, content, source, created_at, updated_at, resolved_at
                FROM ai_memory
                WHERE user_id = ? AND resolved_at IS NULL
                ORDER BY created_at DESC
                LIMIT ?
                """,
                AiMemoryRepository::mapEntry, userId, limit);
    }

    /** Puts a closed note back among the live ones, when the athlete says the problem is back. */
    public boolean reopen(UUID id, UUID userId) {
        return jdbc.update("""
                UPDATE ai_memory SET resolved_at = NULL, resolved_because = NULL
                WHERE id = ? AND user_id = ?
                """, id, userId) > 0;
    }

    /** One row, in the one shape every read here returns. */
    private static MemoryEntry mapEntry(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        java.sql.Timestamp resolved = rs.getTimestamp("resolved_at");
        return new MemoryEntry(
                rs.getObject("id", UUID.class),
                rs.getString("content"),
                MemorySource.valueOf(rs.getString("source")),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                resolved == null ? null : resolved.toInstant());
    }

    /**
     * The one memory of a source, replaced by this one: the goals sentence by the next.
     *
     * <p>Transactional here rather than at the caller, like {@code ActivityRepository}: the caller
     * embeds the sentence first, a call to the provider, and a transaction around that held a pooled
     * connection for the whole call (giro 6). Here the delete and the insert are one transaction, so
     * the athlete never has none; and under a lock for the athlete and the source, like
     * {@code ActivitySourceRepository.lockProvider}, so never two - two «Analizza» at once each
     * deleted the old row and inserted their own, the second not seeing the first's insert (giro 7).
     */
    @Transactional
    public void replaceTheOne(UUID id, UUID userId, String content, float[] embedding, MemorySource source) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {
            if (rs.next()) { /* Acquiring the lock is the result. */ }
            return null;
        }, "ai-memory:" + userId + ":" + source.name());
        jdbc.update("DELETE FROM ai_memory WHERE user_id = ? AND source = ?", userId, source.name());
        save(id, userId, content, embedding, source);
    }

    /**
     * Deletes one memory.
     *
     * <p>Scoped by user id as well as by memory id, so a guessed identifier deletes nothing.
     *
     * @return true when a row was actually removed
     */
    public boolean deleteByIdAndUserId(UUID id, UUID userId) {
        return jdbc.update("DELETE FROM ai_memory WHERE id = ? AND user_id = ?", id, userId) > 0;
    }

    /**
     * Rewrites one memory, text and vector together.
     *
     * <p>Both, always. The embedding is what the coach searches by, so leaving the old one in place
     * would mean a note that reads one way and is recalled by another — corrected text that still
     * surfaces for the question the original answered, and never for the question the correction is
     * about. That is worse than not being able to edit at all, because nothing on screen would
     * suggest it.
     *
     * <p>Scoped by user id as well as memory id, so a guessed identifier rewrites nothing.
     *
     * @return true when a row was actually changed
     */
    public boolean updateContent(UUID id, UUID userId, String content, float[] embedding) {
        return jdbc.update("""
                UPDATE ai_memory SET content = ?, embedding = ?::vector
                WHERE id = ? AND user_id = ?
                """, content, toVectorLiteral(embedding), id, userId) > 0;
    }

    /**
     * The words of one note, if it is this athlete's: what a correction compares with before it pays for
     * an embedding (verifica del server del taglio 7, D2). Scoped by user id as well as memory id, like
     * every read here.
     */
    public Optional<String> contentOf(UUID id, UUID userId) {
        return jdbc.query("SELECT content FROM ai_memory WHERE id = ? AND user_id = ?",
                (rs, row) -> rs.getString("content"), id, userId).stream().findFirst();
    }

    /** How many memories this athlete wrote themselves, for the ceiling on manual notes. */
    public int countBySourceFor(UUID userId, MemorySource source) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM ai_memory WHERE user_id = ? AND source = ?",
                Integer.class, userId, source.name());
        return count == null ? 0 : count;
    }

    /**
     * Drops the oldest machine-written memories beyond a cap, leaving the athlete's own untouched.
     *
     * <p>It used to delete only {@code INSIGHT}, which had two consequences. Summaries written by
     * the chat compaction would never have been pruned, moving unbounded growth from
     * {@code chat_messages} into this table. And the cap did not bind: the caller fired when the
     * *total* passed the limit, while the OFFSET counted insights alone, so an athlete with four
     * hundred notes and two hundred insights triggered a prune that deleted nothing.
     *
     * <p>Now both the trigger and the OFFSET count the same set — everything generated — so the
     * number means what it says. Notes the athlete asked for are never candidates: those go only
     * when they press Forget.
     *
     * @param keepAtMost how many generated memories to keep, newest first
     * @return how many were deleted
     */
    public int pruneOldestGenerated(UUID userId, int keepAtMost) {
        return jdbc.update("""
                DELETE FROM ai_memory
                WHERE id IN (
                    SELECT id FROM ai_memory
                    WHERE user_id = ? AND source IN (%s)
                    ORDER BY created_at DESC
                    OFFSET ?
                )
                """.formatted(GENERATED), userId, keepAtMost);
    }

    /** How many memories this athlete has that the application wrote for itself. */
    public int countGeneratedFor(UUID userId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM ai_memory
                WHERE user_id = ? AND source IN (%s)
                """.formatted(GENERATED), Integer.class, userId);
        return count == null ? 0 : count;
    }

    /**
     * The sources the application wrote for itself, from {@link MemorySource#isGenerated()} and not
     * written out a second time: the two queries above listed INSIGHT and CHAT_SUMMARY while the enum
     * - and DECISIONI - also counted SELF_REPORT, so the notes read out of check-ups, marked dates and
     * skipped sessions grew without a ceiling (scan, giro 3, S-186). Enum names, so nothing from
     * outside ever reaches this string.
     */
    private static final String GENERATED = java.util.Arrays.stream(MemorySource.values())
            .filter(MemorySource::isGenerated)
            .map(source -> "'" + source.name() + "'")
            .collect(java.util.stream.Collectors.joining(", "));

    /**
     * Renders a float array the way pgvector expects it: {@code [0.1,0.2,...]}.
     *
     * <p>Built here rather than concatenated at the call site, and always passed as a bound
     * parameter with an explicit {@code ::vector} cast, so no caller can smuggle SQL into it.
     */
    private String toVectorLiteral(float[] embedding) {
        StringJoiner joiner = new StringJoiner(",", "[", "]");
        for (float value : embedding) {
            joiner.add(Float.toString(value));
        }
        return joiner.toString();
    }
}
