package app.koraei.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.ChatMessageView;
import app.koraei.dto.ConversationSummary;
import app.koraei.model.ChatMessage;
import app.koraei.repository.ChatMessageRepository;
import app.koraei.repository.ChatRepository;

/**
 * Reads conversations for display (RF-10).
 *
 * <p>Separate from {@link ChatService}, which does the expensive, paid work of producing an
 * answer. Rendering a thread must stay a cheap database read.
 *
 * <p>Assistant replies are re-sanitised on the way out rather than stored as HTML: keeping the
 * original Markdown means a future improvement to the sanitizer protects messages that are
 * already in the database (spec §7.8).
 */
@Service
public class ChatHistoryService {

    private final ChatRepository conversations;
    private final ChatMessageRepository messages;
    private final CoachReplyRenderer renderer;

    public ChatHistoryService(
            ChatRepository conversations, ChatMessageRepository messages, CoachReplyRenderer renderer) {
        this.conversations = conversations;
        this.messages = messages;
        this.renderer = renderer;
    }

    /** The whole thread, oldest first. Returns empty for a conversation that is not the caller's. */
    @Transactional(readOnly = true)
    public List<ChatMessageView> messagesOf(UUID conversationId, UUID userId) {
        return messages.findByConversationIdAndUserIdOrderByCreatedAt(conversationId, userId).stream()
                .map(this::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<UUID> mostRecentConversationId(UUID userId) {
        return conversations.findMostRecent(userId).map(conversation -> conversation.getId());
    }

    @Transactional(readOnly = true)
    public List<ConversationSummary> recentConversations(UUID userId, Pageable pageable) {
        return conversations.findByUserIdOrderByCreatedAtDesc(userId, pageable).stream()
                .map(conversation -> new ConversationSummary(
                        conversation.getId(), conversation.getTitle(), conversation.getCreatedAt()))
                .toList();
    }

    private ChatMessageView toView(ChatMessage message) {
        boolean fromCoach = message.getRole() == ChatMessage.Role.ASSISTANT;
        return new ChatMessageView(
                fromCoach,
                // The athlete's own words are escaped by the template; only the coach's Markdown
                // is turned into HTML, and only through the sanitizer.
                fromCoach ? renderer.toSafeHtml(message.getContent()) : message.getContent(),
                message.getCreatedAt());
    }
}
