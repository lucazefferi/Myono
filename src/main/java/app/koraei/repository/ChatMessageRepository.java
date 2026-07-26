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
}
