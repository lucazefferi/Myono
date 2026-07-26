package app.koraei.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One thread of conversation with the coach (RF-10).
 *
 * <p>Conversations are kept so an athlete can return to a discussion, and so the last few
 * exchanges can be replayed to the model as context. The title is simply the first question,
 * truncated — generating one with the model would cost a second call for something nobody reads
 * twice.
 */
@Entity
@Table(name = "chat_conversations")
public class ChatConversation {

    /** Longest title stored; the column is VARCHAR(120). */
    private static final int MAX_TITLE = 120;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "title", nullable = false, length = MAX_TITLE)
    private String title;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected ChatConversation() {
    }

    public ChatConversation(UUID id, UUID userId, String firstQuestion) {
        this.id = id;
        this.userId = userId;
        this.title = toTitle(firstQuestion);
    }

    /** Trims the opening question into something that fits a list entry. */
    private static String toTitle(String question) {
        String cleaned = question == null || question.isBlank() ? "New conversation" : question.strip();
        return cleaned.length() <= MAX_TITLE ? cleaned : cleaned.substring(0, MAX_TITLE - 1) + "…";
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
