package app.koraei.model;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A single message in a conversation, with what it cost.
 *
 * <p>Token counts are stored per message on purpose (spec §6.3): it turns cost control from an
 * estimate into a measurement. The daily cap and the spend metric are then a query away, with no
 * dependency on the provider's dashboard, and an athlete whose usage looks abnormal can be
 * identified without guessing.
 */
@Entity
@Table(name = "chat_messages")
public class ChatMessage {

    /** Who produced the message. */
    public enum Role {
        USER,
        ASSISTANT
    }

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "conversation_id", nullable = false, updatable = false)
    private UUID conversationId;

    /** Denormalized so usage can be counted per athlete without a join. */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 10)
    private Role role;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "prompt_tokens")
    private Integer promptTokens;

    @Column(name = "completion_tokens")
    private Integer completionTokens;

    /**
     * The sections the coach offered under this reply, as {@link AppSection} names separated by
     * commas — empty on every other message.
     *
     * <p>Stored rather than worked out when the thread is drawn: the choice belongs to the answer
     * the coach gave that day, and recomputing it would mean asking the model again to re-read a
     * conversation that has already been paid for.
     */
    @Column(name = "links", length = 120)
    private String links;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected ChatMessage() {
    }

    public ChatMessage(UUID id, UUID conversationId, UUID userId, Role role, String content) {
        this.id = id;
        this.conversationId = conversationId;
        this.userId = userId;
        this.role = role;
        this.content = content;
    }

    /**
     * Records the sections offered under this reply.
     *
     * <p>Takes the sections themselves rather than their names, so nothing that is not one of them
     * can be written here — and joins them in the order the coach chose, which is the order they
     * are shown in.
     */
    public void offerSections(List<AppSection> sections) {
        this.links = sections == null || sections.isEmpty()
                ? null
                : sections.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    /**
     * The sections offered under this reply, skipping any name that is no longer one.
     *
     * <p>A constant can be renamed or dropped between two releases, and rows written before that
     * still hold the old name. Skipping is the whole handling: one fewer link under an old message
     * is not worth a failing page.
     */
    public List<AppSection> offeredSections() {
        if (links == null || links.isBlank()) {
            return List.of();
        }
        return Arrays.stream(links.split(","))
                .map(AppSection::named)
                .flatMap(Optional::stream)
                .toList();
    }

    /** Records what the exchange cost, when the provider reports it. */
    public void recordTokens(Integer promptTokens, Integer completionTokens) {
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public Role getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
