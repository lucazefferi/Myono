package app.myono.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.myono.model.ChatMessage;

/** Messages within a conversation, plus the counters that keep AI spending in check. */
public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    /**
     * The tail of a conversation, newest first.
     *
     * <p>Only the recent exchanges are replayed to the model: a long history would cost tokens on
     * every turn for context the answer rarely needs (spec §9.3).
     */
    List<ChatMessage> findByConversationIdAndUserIdOrderByCreatedAtDesc(
            UUID conversationId, UUID userId, Pageable pageable);

    /**
     * Athletes whose stored history has grown past the point where it is worth compacting.
     *
     * <p>Counted across all of an athlete's conversations rather than per conversation: resetting
     * the chat starts a new one but leaves the old messages behind, so per-conversation counting
     * would let an athlete accumulate any amount of history simply by pressing reset.
     *
     * <p>The only query in this repository without a user id, and deliberately so — it is what
     * *finds* the users, and it returns nothing but their ids. Every read of actual content below
     * takes the tenant. Active accounts only: compacting sends the history to the provider, and a
     * suspended account is locked out on purpose (scan, giro 3, S-171).
     */
    @Query("""
            SELECT m.userId FROM ChatMessage m
            WHERE m.userId IN (SELECT u.id FROM UserAccount u WHERE u.accountStatus = 'ACTIVE')
            GROUP BY m.userId
            HAVING count(m) > :threshold
            """)
    List<UUID> findUsersWithMoreMessagesThan(@Param("threshold") long threshold);

    long countByUserId(UUID userId);

    /**
     * How many messages one conversation holds.
     *
     * <p>For the "show earlier messages" control: it appears only when there is something earlier
     * to show, and a count is the cheapest way to know that — the alternative is fetching one row
     * past the page and throwing it away on every render.
     */
    long countByConversationIdAndUserId(UUID conversationId, UUID userId);

    /**
     * The newest message of a role carrying a mark among its links since an instant: the good morning of today
     * ({@code DayBookends}, 23/11), which the message on last night's sleep confirms or changes.
     */
    java.util.Optional<ChatMessage> findFirstByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            UUID userId, ChatMessage.Role role, String mark, java.time.Instant since);

    /**
     * Whether such a message exists, without reading it (27/11): the Load box carries today's good morning in its
     * fingerprint, asked at every render of the Home ({@code ChatHistoryService.openedToday}).
     */
    boolean existsByUserIdAndRoleAndLinksContainingAndCreatedAtGreaterThanEqual(UUID userId, ChatMessage.Role role,
            String mark, java.time.Instant since);

    /** The oldest of an athlete's messages, for compacting them into a note. */
    List<ChatMessage> findByUserIdOrderByCreatedAt(UUID userId, Pageable pageable);

    /** Un messaggio dell'atleta, per la sua notifica (27/11): l'atleta nella query, come ogni lettura. */
    java.util.Optional<ChatMessage> findByIdAndUserId(UUID id, UUID userId);
}
