package app.hybrx.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.ChatDay;
import app.hybrx.exception.NotFoundException;
import app.hybrx.dto.ChatMessageView;
import app.hybrx.dto.ConversationSummary;
import app.hybrx.model.ChatMessage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;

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

    /** Most recent messages rendered in the thread. A display cap, not a data limit. */
    private static final int DISPLAY_LIMIT = 50;

    /** How many more arrive each time the athlete asks for the earlier ones. */
    static final int EARLIER_PAGE = 50;

    /**
     * The most this will ever render into one page.
     *
     * <p>A ceiling on the "show earlier" button rather than on the conversation. Pressing it enough
     * times would otherwise put ten thousand bubbles in one document, which is a page that takes
     * seconds to lay out and a scrollbar with no useful resolution. In practice the ceiling is
     * rarely reached: past a hundred stored messages the nightly compaction keeps the latest sixty
     * and turns the rest into a note ({@code ChatCompactionService}), so the older messages are not
     * in the database either.
     */
    static final int MAX_DISPLAY = 500;

    /** The first page: what a visit to /chat draws before anybody asks for more. */
    public static int firstPage() {
        return DISPLAY_LIMIT;
    }

    /** The next page size up from what is already on screen, capped. */
    public static int nextPage(int shown) {
        // Clamped before the addition, not after. "shown" comes from a query string, and
        // Integer.MAX_VALUE + 50 is a large negative number - which Math.min would then happily
        // accept as the smaller value and hand back as a page size.
        int floor = Math.max(shown, DISPLAY_LIMIT);
        int capped = Math.min(floor, MAX_DISPLAY);
        return Math.min(capped + EARLIER_PAGE, MAX_DISPLAY);
    }

    private final ChatRepository conversations;
    private final ChatMessageRepository messages;
    private final CoachReplyRenderer renderer;

    public ChatHistoryService(
            ChatRepository conversations, ChatMessageRepository messages, CoachReplyRenderer renderer) {
        this.conversations = conversations;
        this.messages = messages;
        this.renderer = renderer;
    }

    /**
     * Refuses a conversation that is not the caller's, before anything is read or rendered.
     *
     * <p>Found in an audit that pointed two athletes at each other's ids. Nothing leaked — every
     * read below is already filtered by user, so the stranger got an empty thread — but the page
     * answered 200 and put the other athlete's conversation id into the hidden field its form
     * posts back. The post was refused too, by {@code ChatService}, so the only defence in the
     * whole path was one check at the far end of it.
     *
     * <p>That is one layer where every other addressable thing in the application has two: ask for
     * a workout that is not yours and the read itself throws. This makes the chat behave the same
     * way — fail at the door, and stop echoing an id that is not the reader's back into their page.
     *
     * <p>{@link NotFoundException}, not a refusal: "no such conversation" and "not yours" must be
     * the same answer, or the difference between them is a way to ask whether an id exists.
     */
    @Transactional(readOnly = true)
    public void requireOwned(UUID conversationId, UUID userId) {
        if (conversationId == null) {
            return;
        }
        conversations.findByIdAndUserId(conversationId, userId).orElseThrow(
                () -> new NotFoundException("No conversation " + conversationId + " for this user"));
    }

    /**
     * One conversation, split into days for display.
     *
     * <p>Grouping here rather than in the template: choosing where a day ends needs a time zone and
     * a comparison with today, and that is derivation, not placement.
     */
    @Transactional(readOnly = true)
    public List<ChatDay> daysOf(UUID conversationId, UUID userId) {
        return daysOf(conversationId, userId, DISPLAY_LIMIT);
    }

    /**
     * The same, showing the most recent {@code limit} messages.
     *
     * <p>Grouped over the whole set rather than per page, which is the reason "show earlier"
     * re-renders the thread instead of prepending a chunk to it: a page boundary that fell in the
     * middle of a day would print that day's heading twice, once above each chunk.
     */
    @Transactional(readOnly = true)
    public List<ChatDay> daysOf(UUID conversationId, UUID userId, int limit) {
        return ChatDay.group(messagesOf(conversationId, userId, limit));
    }

    /** Whether anything older than the {@code shown} most recent messages exists. */
    @Transactional(readOnly = true)
    public boolean hasEarlierThan(UUID conversationId, UUID userId, int shown) {
        if (shown >= MAX_DISPLAY) {
            return false;
        }
        return messages.countByConversationIdAndUserId(conversationId, userId) > shown;
    }

    /**
     * Messages the thread should display, oldest first, capped at the most recent
     * {@value #DISPLAY_LIMIT}. Returns empty for a conversation that is not the caller's.
     *
     * <p>The cap matters because the dashboard resumes the athlete's most recent conversation, so
     * one athlete has one thread that grows for ever. Unbounded, the home page would eventually
     * load and render thousands of rows into a scrolling box 420 pixels tall, on every visit.
     *
     * <p>Capped by count rather than by age deliberately: a month is twenty messages for one
     * athlete and five hundred for another, so it bounds nothing reliably. Fifty is more than
     * anyone scrolls back through in that box, and nothing is lost — the full history stays in the
     * database and in the GDPR export.
     *
     * <p>Note this is a display limit only. What the model receives is capped separately and much
     * more tightly, at ten exchanges, which is what keeps the cost per question flat.
     */
    @Transactional(readOnly = true)
    public List<ChatMessageView> messagesOf(UUID conversationId, UUID userId) {
        return messagesOf(conversationId, userId, DISPLAY_LIMIT);
    }

    /**
     * The same, showing the most recent {@code limit} messages.
     *
     * <p>What the "show earlier messages" button asks for. The limit is clamped here rather than
     * trusted: it arrives in a query parameter, and a number chosen by whoever typed the URL must
     * not be able to ask this application to render a hundred thousand rows.
     */
    @Transactional(readOnly = true)
    public List<ChatMessageView> messagesOf(UUID conversationId, UUID userId, int limit) {
        int safe = Math.min(Math.max(limit, DISPLAY_LIMIT), MAX_DISPLAY);
        // Newest-first from the database so the LIMIT lands on the right end, then reversed for
        // reading order. Fetching all of them and dropping the head would defeat the point.
        List<ChatMessage> newestFirst = messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(
                conversationId, userId, PageRequest.of(0, safe));

        List<ChatMessage> chronological = new ArrayList<>(newestFirst);
        Collections.reverse(chronological);

        return chronological.stream()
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
                message.getCreatedAt(),
                message.offeredSections());
    }
}
