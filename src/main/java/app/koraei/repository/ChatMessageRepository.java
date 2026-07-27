package app.koraei.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.koraei.model.ChatMessage;

/** Messages within a conversation, plus the counters that keep AI spending in check. */
public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    /** Full thread, oldest first, for rendering the page. */
    List<ChatMessage> findByConversationIdAndUserIdOrderByCreatedAt(UUID conversationId, UUID userId);

    /**
     * The tail of a conversation, newest first.
     *
     * <p>Only the recent exchanges are replayed to the model: a long history would cost tokens on
     * every turn for context the answer rarely needs (spec §9.3).
     */
    List<ChatMessage> findByConversationIdAndUserIdOrderByCreatedAtDesc(
            UUID conversationId, UUID userId, Pageable pageable);

    /**
     * How many questions this athlete has asked since a given moment.
     *
     * <p>This is the daily cap (spec §9.9), counted from stored data rather than an in-memory
     * counter, so a restart cannot hand someone a fresh allowance.
     */
    @Query("""
            SELECT count(m) FROM ChatMessage m
            WHERE m.userId = :userId AND m.role = :role AND m.createdAt >= :since
            """)
    long countUserMessagesSince(
            @Param("userId") UUID userId,
            @Param("role") ChatMessage.Role role,
            @Param("since") Instant since);

    /**
     * Athletes whose stored history has grown past the point where it is worth compacting.
     *
     * <p>Counted across all of an athlete's conversations rather than per conversation: resetting
     * the chat starts a new one but leaves the old messages behind, so per-conversation counting
     * would let an athlete accumulate any amount of history simply by pressing reset.
     *
     * <p>The only query in this repository without a user id, and deliberately so — it is what
     * *finds* the users, and it returns nothing but their ids. Every read of actual content below
     * takes the tenant.
     */
    @Query("""
            SELECT m.userId FROM ChatMessage m
            GROUP BY m.userId
            HAVING count(m) > :threshold
            """)
    List<UUID> findUsersWithMoreMessagesThan(@Param("threshold") long threshold);

    long countByUserId(UUID userId);

    /** The oldest of an athlete's messages, for compacting them into a note. */
    List<ChatMessage> findByUserIdOrderByCreatedAt(UUID userId, Pageable pageable);
}
