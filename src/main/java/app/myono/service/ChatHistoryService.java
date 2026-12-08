package app.myono.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import app.myono.exception.NotFoundException;
import app.myono.dto.ChatMessageView;
import app.myono.dto.ChatTurnContext;
import app.myono.model.ChatMessage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;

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
    private final ChatTurnContexts turnContexts;

    public ChatHistoryService(ChatRepository conversations, ChatMessageRepository messages,
            CoachReplyRenderer renderer, ChatTurnContexts turnContexts) {
        this.conversations = conversations;
        this.messages = messages;
        this.renderer = renderer;
        this.turnContexts = turnContexts;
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

    /** Whether anything older than the {@code shown} most recent messages exists. */
    @Transactional(readOnly = true)
    public boolean hasEarlierThan(UUID conversationId, UUID userId, int shown) {
        if (shown >= MAX_DISPLAY) {
            return false;
        }
        return messages.countByConversationIdAndUserId(conversationId, userId) > shown;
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

        // Il contesto che il modello ha avuto per ogni risposta della pagina, in una lettura sola, e solo per
        // gli admin (ADMIN_ACCOUNTS) (04/10, ChatTurnContexts): per tutti gli altri nessuna query.
        Map<UUID, ChatTurnContext> contexts = turnContexts.forReplies(userId, chronological.stream()
                .filter(message -> message.getRole() == ChatMessage.Role.ASSISTANT)
                .map(ChatMessage::getId)
                .toList());
        return chronological.stream()
                .map(message -> toView(message, contexts.get(message.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<UUID> mostRecentConversationId(UUID userId) {
        return conversations.findMostRecent(userId).map(conversation -> conversation.getId());
    }

    /** Quante righe dalla coda della conversazione si guardano per trovare l'ultima del coach. */
    static final int TAIL_FOR_THE_HOME = 6;

    /**
     * L'ultima risposta del coach nella conversazione più recente, se è arrivata dopo {@code since}: per i riquadri della
     * home, che dal 22/11 sanno cosa la chat ha detto oggi ({@link HomeAndChat}). Il testo com'è salvato, il Markdown del
     * coach; vuoto quando oggi la chat non ha parlato.
     *
     * <p>Due letture che c'erano già (la conversazione più recente e la sua coda), e solo quando un riquadro si riscrive:
     * non a ogni apertura della home.
     */
    @Transactional(readOnly = true)
    public Optional<String> latestFromTheCoach(UUID userId, java.time.Instant since) {
        return mostRecentConversationId(userId)
                .flatMap(id -> messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(id, userId,
                                PageRequest.of(0, TAIL_FOR_THE_HOME)).stream()
                        .filter(message -> message.getRole() == ChatMessage.Role.ASSISTANT)
                        .filter(message -> message.getCreatedAt() != null && message.getCreatedAt().isAfter(since))
                        .map(ChatMessage::getContent)
                        .filter(content -> content != null && !content.isBlank())
                        .findFirst());
    }

    /**
     * Se l'atleta ha scritto in chat dopo un istante (01/12): il consiglio in testa mosso dopo un suo turno di chat si
     * riscrive al ritorno alla Home, nella sua spesa ({@code DashboardCommentService.loadDue}). Fino al 01/12 qui c'era il
     * buongiorno di oggi, che riscriveva il consiglio: lo stesso evento pagato due volte.
     */
    @Transactional(readOnly = true)
    public boolean wroteSince(UUID userId, java.time.Instant since) {
        return messages.existsByUserIdAndRoleAndCreatedAtGreaterThan(userId, ChatMessage.Role.USER, since);
    }

    private ChatMessageView toView(ChatMessage message, ChatTurnContext context) {
        boolean fromCoach = message.getRole() == ChatMessage.Role.ASSISTANT;
        return new ChatMessageView(
                fromCoach,
                // The athlete's own words are escaped by the template; only the coach's Markdown
                // is turned into HTML, and only through the sanitizer.
                fromCoach ? renderer.toSafeHtml(message.getContent()) : message.getContent(),
                message.getCreatedAt(),
                message.offeredSections(),
                fromCoach ? message.lookedAt() : null,
                fromCoach ? context : null,
                fromCoach ? message.eventToEdit() : null,
                fromCoach ? message.resultFor() : null,
                fromCoach ? message.ofTheDay() : null,
                // La nota (01/12), sotto ogni risposta scritta dal modello, nella lingua in cui è scritta: il segno sul
                // messaggio lo mette chi lo salva (ChatService), mai sotto una frase del server - una conferma, un
                // promemoria, un rifiuto fisso (revisione del codice dell'01/12).
                fromCoach && message.noteIn() != null ? CoachTopicPolicy.diagnosisNote(message.noteIn()) : null,
                message.getId(),
                // Quello che il «Fatto» ha cambiato, e il suo «Annulla» (08/12, CoachUndo): JSON del server.
                fromCoach ? doneCardOf(message) : null,
                fromCoach && message.undo() != null,
                fromCoach ? message.undoneAt() : null);
    }

    /** Il mapper della carta di un «Fatto»: testi e una sezione, scritti da {@code CoachActionTurns}. */
    private static final tools.jackson.databind.ObjectMapper JSON = new tools.jackson.databind.ObjectMapper();

    /** La carta salvata sul messaggio, o null: una carta che non si legge lascia la frase, mai un 500 sulla chat. */
    private static app.myono.dto.ProposalCard doneCardOf(ChatMessage message) {
        if (message.doneCard() == null) {
            return null;
        }
        try {
            return JSON.readValue(message.doneCard(), CoachUndo.DoneCard.class).drawn();
        } catch (tools.jackson.core.JacksonException unreadable) {
            return null;
        }
    }
}
