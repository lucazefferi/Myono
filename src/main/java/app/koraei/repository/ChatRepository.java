package app.koraei.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.koraei.model.ChatConversation;

/** Conversations, always scoped to their owner (spec §7.6). */
public interface ChatRepository extends JpaRepository<ChatConversation, UUID> {

    Optional<ChatConversation> findByIdAndUserId(UUID id, UUID userId);

    /** Serialises proposal/confirmation for one thread, preventing a double "sì" from writing twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ChatConversation c WHERE c.id = :id AND c.userId = :userId")
    Optional<ChatConversation> lockByIdAndUserId(
            @Param("id") UUID id, @Param("userId") UUID userId);

    List<ChatConversation> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    /**
     * The athlete's most recent conversation, used when they simply start typing without picking
     * one.
     */
    @Query("SELECT c FROM ChatConversation c WHERE c.userId = :userId ORDER BY c.createdAt DESC LIMIT 1")
    Optional<ChatConversation> findMostRecent(@Param("userId") UUID userId);
}
