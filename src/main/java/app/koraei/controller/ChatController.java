package app.koraei.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.koraei.dto.ChatReply;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.ChatHistoryService;
import app.koraei.service.ChatService;
import app.koraei.service.DashboardCommentService;

/**
 * The chat screen (RF-10).
 *
 * <p>Sending a message returns only the thread fragment, so the page never reloads. The same
 * fragment renders on a full page load, which keeps the markup for a message defined once.
 */
@Controller
public class ChatController {

    private final ChatService chat;
    private final ChatHistoryService history;
    private final CurrentUserProvider currentUserProvider;
    private final DashboardCommentService boxComments;

    public ChatController(ChatService chat, ChatHistoryService history,
            CurrentUserProvider currentUserProvider, DashboardCommentService boxComments) {
        this.chat = chat;
        this.history = history;
        this.currentUserProvider = currentUserProvider;
        this.boxComments = boxComments;
    }

    /** As long as a question this page would accept, so a link cannot smuggle in more. */
    private static final int MAX_PREFILLED_QUESTION = 2000;

    /**
     * The chat, on its own screen.
     *
     * @param ask a question carried in from a suggestion on the dashboard. It lands in the input
     *            already typed, for the athlete to send or edit - never sent for them. Arriving on
     *            a page that has already spent a billed call on a question nobody has read is not
     *            something a link should be able to do. Rendered with {@code th:value}, so it is
     *            escaped like any other request parameter, and cut here to the length the field
     *            itself accepts.
     */
    @GetMapping("/chat")
    public String chatPage(@RequestParam(name = "ask", required = false) String ask, Model model) {
        CurrentUser user = currentUserProvider.get();
        UUID latest = history.mostRecentConversationId(user.id()).orElse(null);
        model.addAttribute("ask", ask == null ? null
                : ask.strip().substring(0, Math.min(ask.strip().length(), MAX_PREFILLED_QUESTION)));
        return renderThread(model, user.id(), latest);
    }

    @GetMapping("/chat/{conversationId}")
    public String conversation(@PathVariable UUID conversationId, Model model) {
        CurrentUser user = currentUserProvider.get();
        return renderThread(model, user.id(), conversationId);
    }

    /**
     * The same thread with a page of older messages added, for the button at the top of it.
     *
     * <p>The whole thread comes back rather than just the older chunk. Day headings are computed
     * over the set being drawn, so prepending a chunk would print a day's heading twice whenever
     * the page boundary fell inside a day — and it keeps one rendering path for the thread instead
     * of two that have to agree.
     *
     * <p>A GET, because it reads. {@code shown} is a hint about what is already on screen and is
     * clamped in the service: it arrives in a query string, so a number somebody typed must not be
     * able to ask this application to render a hundred thousand rows.
     */
    @GetMapping("/chat/{conversationId}/earlier")
    public String earlier(@PathVariable UUID conversationId,
            @RequestParam(name = "shown", defaultValue = "0") int shown, Model model) {

        CurrentUser user = currentUserProvider.get();
        putThreadOnModel(model, user.id(), conversationId, ChatHistoryService.nextPage(shown));
        return "fragments/chat-messages :: threadRefresh";
    }

    /**
     * Sends a question and returns the updated thread — the thread alone.
     *
     * <p>This used to return {@code "chat/index"}, the whole page. The form posts with
     * {@code hx-target="#thread"}, so HTMX dutifully swapped an entire page — navbar, hero, chat
     * card and all — inside the chat card, and the interface appeared twice, nested. The two GET
     * handlers below genuinely do want the full page; only this one does not, which is why the
     * model population and the view name are now separate.
     *
     * <p>Renders the same fragment when the coach could not answer, so the athlete sees their own
     * message plus an explanation rather than an error page.
     */
    @PostMapping("/chat/messages")
    public String sendMessage(
            @RequestParam String message,
            @RequestParam(required = false) UUID conversationId,
            Model model) {

        CurrentUser user = currentUserProvider.get();
        ChatReply reply = chat.ask(user.id(), conversationId, message);

        // The reply's own id when it has one - it is authoritative, including on failures that
        // happened after the thread was created. Falling back to the incoming id lost the thread
        // on every provider error, so the question was stored and then unreachable.
        UUID thread = reply.conversationId() != null ? reply.conversationId() : conversationId;
        model.addAttribute("errorKey", reply.messageKey());
        putThreadOnModel(model, user.id(), thread);
        return "fragments/chat-messages :: threadRefresh";
    }

    /** Puts one conversation on the model and returns the full page that draws it. */
    private String renderThread(Model model, UUID userId, UUID conversationId) {
        putThreadOnModel(model, userId, conversationId);
        // Questions asked under a dashboard box, which are answered there and kept here. Only on
        // the full page: the HTMX handlers above swap the thread alone and this sits outside it.
        model.addAttribute("boxRecap", boxComments.recentBoxQuestions(userId));
        return "chat/index";
    }

    private void putThreadOnModel(Model model, UUID userId, UUID conversationId) {
        putThreadOnModel(model, userId, conversationId, ChatHistoryService.firstPage());
    }

    private void putThreadOnModel(Model model, UUID userId, UUID conversationId, int limit) {
        model.addAttribute("conversationId", conversationId);
        var shown = conversationId == null
                ? List.<app.koraei.dto.ChatMessageView>of()
                : history.messagesOf(conversationId, userId, limit);
        model.addAttribute("messages", shown);
        model.addAttribute("chatDays",
                conversationId == null ? List.of() : history.daysOf(conversationId, userId, limit));
        // What the button needs: whether to appear at all, and what to ask for next. The count of
        // messages actually drawn, not the limit that was requested - a conversation of sixty asked
        // for a hundred still has sixty on screen, and the next request must say so.
        model.addAttribute("shownCount", shown.size());
        model.addAttribute("hasEarlier", conversationId != null
                && history.hasEarlierThan(conversationId, userId, shown.size()));
        model.addAttribute("conversations",
                history.recentConversations(userId, PageRequest.of(0, 10)));
    }
}
