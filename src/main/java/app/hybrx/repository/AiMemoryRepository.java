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
     * Stores one note in place of older ones on the same subject, in one transaction (22/10): the new row, and the old
     * ones closed with the reason - in «Non più vere» on the memory page, not deleted. Only the athlete's own open notes
     * close: a habit is closed by the data, and somebody else's id closes nothing.
     */
    @org.springframework.transaction.annotation.Transactional
    public void saveReplacing(UUID id, UUID userId, String content, float[] embedding, MemorySource source,
            List<UUID> replaced, String because) {
        save(id, userId, content, embedding, source);
        for (UUID old : replaced) {
            closeNote(old, userId, because);
        }
    }

    /**
     * Le sorgenti delle note che il riordino di notte guarda (V219, 08/11): quelle scritte dall'applicazione e quelle che
     * l'atleta aveva chiesto di ricordare (CHAT_NOTE, fino al 03/10). Non l'obiettivo del profilo, che ha la sua regola, e
     * non le abitudini, che non hanno un vettore e le riscrive la notte. Il 22/10 le CHAT_NOTE restavano fuori, perché
     * parole sue; dal 07/11 una nota nuova le sostituisce come le altre, e restavano aperte solo quelle già superate.
     */
    private static final String NOTE_SOURCES = "('SELF_REPORT', 'CHAT_SUMMARY', 'CHAT_NOTE')";

    /**
     * Gli atleti con note aperte da riordinare e non ancora riordinati ({@code users.notes_tidied_at} vuoto, V219): al più
     * {@code limit} per notte.
     */
    public List<UUID> athletesWithNotesToTidy(int limit) {
        return jdbc.queryForList("""
                SELECT u.id FROM users u
                WHERE u.notes_tidied_at IS NULL
                  AND EXISTS (SELECT 1 FROM ai_memory m
                              WHERE m.user_id = u.id AND m.resolved_at IS NULL AND m.hidden_at IS NULL
                                AND m.embedding IS NOT NULL AND m.source IN """ + NOTE_SOURCES + """
                              )
                ORDER BY u.id
                LIMIT ?
                """, UUID.class, limit);
    }

    /** Le note aperte di un atleta che il riordino guarda, dalla più recente; al più {@code limit}. */
    public List<MemoryEntry> openNotesToTidy(UUID userId, int limit) {
        return jdbc.query("""
                SELECT id, content, source, created_at, updated_at, resolved_at, hidden_at, habit_detail
                FROM ai_memory
                WHERE user_id = ? AND resolved_at IS NULL AND hidden_at IS NULL AND embedding IS NOT NULL
                  AND source IN """ + NOTE_SOURCES + """

                ORDER BY created_at DESC, id
                LIMIT ?
                """, AiMemoryRepository::mapEntry, userId, limit);
    }

    /**
     * Le coppie di note aperte vicine, la più recente con ognuna delle più vecchie entro {@code maxDistance}: il lavoro
     * dei vettori al database, una query per atleta.
     */
    public List<UUID[]> nearPairs(UUID userId, double maxDistance) {
        return jdbc.query("""
                SELECT a.id AS newer, b.id AS older
                FROM ai_memory a
                JOIN ai_memory b ON b.user_id = a.user_id AND b.id <> a.id
                    AND (b.created_at < a.created_at OR (b.created_at = a.created_at AND b.id > a.id))
                WHERE a.user_id = ?
                  AND a.resolved_at IS NULL AND b.resolved_at IS NULL
                  AND a.hidden_at IS NULL AND b.hidden_at IS NULL
                  AND a.embedding IS NOT NULL AND b.embedding IS NOT NULL
                  AND a.source IN """ + NOTE_SOURCES + """
                  AND b.source IN """ + NOTE_SOURCES + """

                  AND a.embedding <=> b.embedding <= ?
                ORDER BY a.created_at DESC, a.embedding <=> b.embedding
                """, (rs, row) -> new UUID[] {rs.getObject("newer", UUID.class), rs.getObject("older", UUID.class)},
                userId, maxDistance);
    }

    /** L'atleta le cui note sono state riordinate: la volta sola (V219). */
    public void markTidied(UUID userId) {
        jdbc.update("UPDATE users SET notes_tidied_at = now() WHERE id = ? AND notes_tidied_at IS NULL", userId);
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
        // fastidio passato e' esattamente il difetto per cui si e' potuta chiudere. E solo le righe
        // con un vettore: le abitudini a chiave non ne hanno (V129), e un operatore su NULL e' NULL.
        return jdbc.query("""
                SELECT id, content, source, created_at, updated_at, resolved_at, hidden_at, habit_detail,
                       embedding <=> ?::vector AS distance
                FROM ai_memory
                WHERE user_id = ?
                  AND resolved_at IS NULL
                  AND embedding IS NOT NULL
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
                SELECT id, content, source, created_at, updated_at, resolved_at, hidden_at, habit_detail
                FROM ai_memory
                WHERE user_id = ?
                ORDER BY resolved_at IS NOT NULL, created_at DESC
                LIMIT ?
                """,
                AiMemoryRepository::mapEntry, userId, limit);
    }

    /**
     * The open ones only: what still binds a recommendation, newest first.
     *
     * <p>Without the habits the athlete hid: those rows exist for the page and for the night that
     * keeps them current, and for nobody else.
     */
    public List<MemoryEntry> findOpen(UUID userId, int limit) {
        return jdbc.query("""
                SELECT id, content, source, created_at, updated_at, resolved_at, hidden_at, habit_detail
                FROM ai_memory
                WHERE user_id = ? AND resolved_at IS NULL AND hidden_at IS NULL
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
        java.sql.Timestamp hidden = rs.getTimestamp("hidden_at");
        return new MemoryEntry(
                rs.getObject("id", UUID.class),
                rs.getString("content"),
                MemorySource.valueOf(rs.getString("source")),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                resolved == null ? null : resolved.toInstant(),
                hidden == null ? null : hidden.toInstant(),
                rs.getString("habit_detail"));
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
     * <p>Scoped by user id as well as memory id, so a guessed identifier rewrites nothing. <b>Notes
     * only</b> ({@code habit_key IS NULL}, 03/10): a habit is the night's to write and the athlete's to
     * set aside, not to reword - the next night would put its sentence back anyway, and the vector
     * written here would stay on a row the design keeps without one (analisi di sicurezza del 03/10).
     *
     * @return true when a row was actually changed
     */
    public boolean updateContent(UUID id, UUID userId, String content, float[] embedding) {
        return jdbc.update("""
                UPDATE ai_memory SET content = ?, embedding = ?::vector
                WHERE id = ? AND user_id = ? AND habit_key IS NULL
                """, content, toVectorLiteral(embedding), id, userId) > 0;
    }

    /**
     * The words of one note, if it is this athlete's: what a correction compares with before it pays for
     * an embedding (verifica del server del taglio 7, D2). Scoped by user id as well as memory id, like
     * every read here, and to notes only, like the update it precedes: a habit's id reads as «no such note».
     */
    public Optional<String> contentOf(UUID id, UUID userId) {
        return jdbc.query("SELECT content FROM ai_memory WHERE id = ? AND user_id = ? AND habit_key IS NULL",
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
        // Not the habits: they have their own ceiling (twenty) and their own night, and pruning them
        // by created_at took the oldest - hidden_at included - first (analisi del 03/10).
        return jdbc.update("""
                DELETE FROM ai_memory
                WHERE id IN (
                    SELECT id FROM ai_memory
                    WHERE user_id = ? AND source IN (%s) AND habit_key IS NULL
                    ORDER BY created_at DESC
                    OFFSET ?
                )
                """.formatted(GENERATED), userId, keepAtMost);
    }

    /** How many memories this athlete has that the application wrote for itself - habits apart, like the pruning. */
    public int countGeneratedFor(UUID userId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM ai_memory
                WHERE user_id = ? AND source IN (%s) AND habit_key IS NULL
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
     * Writes or rewrites one habit: one row per athlete and key, no vector.
     *
     * <p>{@code ON CONFLICT} on the partial unique index of V129, and the update only when the
     * sentence or the detail changed: an unchanged row is not touched. The detail - the numbers behind
     * the fact, V131 - moves almost every night; the home's advice fingerprint reads a habit's sentence
     * and not its {@code updated_at} (03/10), so a moving count does not rewrite the home. Returns the
     * rows written, so the night can say how many habits are new or changed rather than how many it
     * looked at.
     */
    public int upsertHabit(UUID id, UUID userId, String key, String sentence, String detail) {
        return jdbc.update("""
                INSERT INTO ai_memory (id, user_id, content, source, habit_key, habit_detail)
                VALUES (?, ?, ?, 'INSIGHT', ?, ?)
                ON CONFLICT (user_id, habit_key) WHERE habit_key IS NOT NULL
                DO UPDATE SET content = EXCLUDED.content, habit_detail = EXCLUDED.habit_detail
                WHERE ai_memory.content IS DISTINCT FROM EXCLUDED.content
                   OR ai_memory.habit_detail IS DISTINCT FROM EXCLUDED.habit_detail
                """, id, userId, sentence, key, detail);
    }

    /**
     * Takes down the habits that did not hold tonight: every {@code INSIGHT} row of this athlete
     * whose key is not among {@code keys} — and the keyless ones, which are the one-sentence-a-night
     * habits the model wrote before 03/10. <b>The hidden ones go too, after a grace</b>: a habit the
     * athlete set aside with «Non è così» survives a drop for {@code hiddenGraceDays} from the hiding,
     * so a key sitting on a threshold - gone one night, back the next - does not come back in their
     * face; past that, a hidden habit the data no longer support is deleted, and if the data support
     * it again later it is a new, visible row (Luca, 03/10: <i>«devono poter tornare se tornano
     * vere»</i>, over the earlier choice of keeping them hidden for good).
     *
     * @return how many were deleted
     */
    public int deleteHabitsNotIn(UUID userId, java.util.Set<String> keys, int hiddenGraceDays) {
        String stillHidden = " AND (hidden_at IS NULL OR hidden_at < now() - make_interval(days => ?))";
        if (keys.isEmpty()) {
            return jdbc.update("DELETE FROM ai_memory WHERE user_id = ? AND source = 'INSIGHT'" + stillHidden,
                    userId, hiddenGraceDays);
        }
        String placeholders = String.join(", ", java.util.Collections.nCopies(keys.size(), "?"));
        Object[] args = new Object[keys.size() + 2];
        args[0] = userId;
        args[1] = hiddenGraceDays;
        int i = 2;
        for (String key : keys) {
            args[i++] = key;
        }
        return jdbc.update("DELETE FROM ai_memory WHERE user_id = ? AND source = 'INSIGHT'" + stillHidden
                + " AND (habit_key IS NULL OR habit_key NOT IN (" + placeholders + "))", args);
    }

    /** The keys of this athlete's habits that hold and are not hidden, for the rules written in Java. */
    public java.util.Set<String> findHabitKeys(UUID userId) {
        return new java.util.LinkedHashSet<>(jdbc.query("""
                SELECT habit_key FROM ai_memory
                WHERE user_id = ? AND habit_key IS NOT NULL AND hidden_at IS NULL
                ORDER BY created_at
                """, (rs, row) -> rs.getString("habit_key"), userId));
    }

    /** «Non è così»: the habit stays and stays current, and leaves every prompt. Habits only. */
    public boolean hideHabit(UUID id, UUID userId) {
        return jdbc.update("""
                UPDATE ai_memory SET hidden_at = now()
                WHERE id = ? AND user_id = ? AND habit_key IS NOT NULL AND hidden_at IS NULL
                """, id, userId) > 0;
    }

    /** The reverse of {@link #hideHabit}. */
    public boolean unhideHabit(UUID id, UUID userId) {
        return jdbc.update("""
                UPDATE ai_memory SET hidden_at = NULL
                WHERE id = ? AND user_id = ? AND habit_key IS NOT NULL AND hidden_at IS NOT NULL
                """, id, userId) > 0;
    }

    /**
     * Una nota da scrivere con la sua data (09/11): il giorno in cui quello che dice è stato detto, non quello in cui il
     * riordino l'ha riscritta. Null vuol dire adesso.
     */
    public record DatedNote(UUID id, String content, float[] embedding, MemorySource source, java.time.Instant said) {
    }

    /**
     * Le note che prendono il posto delle vecchie, ognuna su un argomento solo e con la sua data, e le vecchie chiuse
     * con il perché: in una transazione, come {@link #saveReplacing(UUID, UUID, String, float[], MemorySource, List,
     * String)}. Fino al 09/11 il riordino di notte scriveva una nota sola, datata quella notte: «ginocchio e soleo, tono
     * colloquiale, focaccia ai fichi d'India», del 09/11, fatta di note di ottobre.
     */
    @Transactional
    public void saveReplacing(UUID userId, List<DatedNote> notes, List<UUID> replaced, String because) {
        for (DatedNote note : notes) {
            java.sql.Timestamp said = note.said() == null ? null : java.sql.Timestamp.from(note.said());
            jdbc.update("""
                    INSERT INTO ai_memory (id, user_id, content, embedding, source, created_at, updated_at)
                    VALUES (?, ?, ?, ?::vector, ?, COALESCE(?, now()), COALESCE(?, now()))
                    """, note.id(), userId, note.content(), toVectorLiteral(note.embedding()), note.source().name(),
                    said, said);
        }
        for (UUID old : replaced) {
            closeNote(old, userId, because);
        }
    }

    /** Quando una nota è stata controllata l'ultima volta, e la domanda in attesa se c'è (V224). */
    public record FollowUp(String question, java.time.Instant at) {
    }

    /** Le note aperte dell'atleta già chieste o confermate, per id: una query sola per tutte. */
    public java.util.Map<UUID, FollowUp> followUps(UUID userId) {
        java.util.Map<UUID, FollowUp> found = new java.util.HashMap<>();
        jdbc.query("""
                SELECT id, follow_up_question, follow_up_at FROM ai_memory
                WHERE user_id = ? AND resolved_at IS NULL AND habit_key IS NULL AND follow_up_at IS NOT NULL
                """, rs -> {
            found.put(rs.getObject("id", UUID.class), new FollowUp(rs.getString("follow_up_question"),
                    rs.getTimestamp("follow_up_at").toInstant()));
        }, userId);
        return found;
    }

    /** La domanda fatta su una nota aperta dell'atleta: si mostra nel check-up finché non ha risposta. */
    public boolean ask(UUID id, UUID userId, String question) {
        return jdbc.update("""
                UPDATE ai_memory SET follow_up_question = ?, follow_up_at = now()
                WHERE id = ? AND user_id = ? AND habit_key IS NULL AND resolved_at IS NULL
                """, question, id, userId) > 0;
    }

    /**
     * La domanda in attesa più recente, fatta dopo {@code since}, su una nota ancora aperta: quella che il check-up
     * mostra.
     */
    public Optional<PendingQuestion> pendingQuestion(UUID userId, java.time.Instant since) {
        return jdbc.query("""
                SELECT id, follow_up_question FROM ai_memory
                WHERE user_id = ? AND resolved_at IS NULL AND habit_key IS NULL
                  AND follow_up_question IS NOT NULL AND follow_up_at > ?
                ORDER BY follow_up_at DESC
                LIMIT 1
                """, (rs, row) -> new PendingQuestion(rs.getObject("id", UUID.class),
                rs.getString("follow_up_question")), userId, java.sql.Timestamp.from(since)).stream().findFirst();
    }

    /** Una domanda in attesa: la nota e le parole. */
    public record PendingQuestion(UUID noteId, String question) {
    }

    /**
     * «Fa ancora male»: la nota resta aperta, controllata adesso, e la domanda esce dal check-up. Solo una nota
     * dell'atleta con una domanda in attesa.
     */
    public boolean confirm(UUID id, UUID userId) {
        return jdbc.update("""
                UPDATE ai_memory SET follow_up_question = NULL, follow_up_at = now()
                WHERE id = ? AND user_id = ? AND habit_key IS NULL AND resolved_at IS NULL
                  AND follow_up_question IS NOT NULL
                """, id, userId) > 0;
    }

    /** «È passato»: la nota si chiude con il perché, e la domanda esce dal check-up. */
    @Transactional
    public boolean closeAsked(UUID id, UUID userId, String because) {
        return jdbc.update("""
                UPDATE ai_memory SET resolved_at = now(), resolved_because = ?, follow_up_question = NULL
                WHERE id = ? AND user_id = ? AND habit_key IS NULL AND resolved_at IS NULL
                  AND follow_up_question IS NOT NULL
                """, because, id, userId) > 0;
    }

    /**
     * Closes one of the athlete's own notes: the columns of V52 that nothing ever wrote until 03/10.
     * Notes only ({@code habit_key IS NULL}): a habit is closed by the data.
     */
    public boolean closeNote(UUID id, UUID userId, String because) {
        return jdbc.update("""
                UPDATE ai_memory SET resolved_at = now(), resolved_because = ?
                WHERE id = ? AND user_id = ? AND habit_key IS NULL AND resolved_at IS NULL
                """, because, id, userId) > 0;
    }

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
