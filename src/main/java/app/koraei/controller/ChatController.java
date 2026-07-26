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

    public ChatController(ChatService chat, ChatHistoryService history, CurrentUserProvider currentUserProvider) {
        this.chat = chat;
        this.history = history;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/chat")
    public String chatPage(Model model) {
        CurrentUser user = currentUserProvider.get();
        UUID latest = history.mostRecentConversationId(user.id()).orElse(null);
        return renderThread(model, user.id(), latest);
    }

    @GetMapping("/chat/{conversationId}")
    public String conversation(@PathVariable UUID conversationId, Model model) {
        CurrentUser user = currentUserProvider.get();
        return renderThread(model, user.id(), conversationId);
    }

    /**
     * Sends a question and returns the updated thread.
     *
     * <p>Always renders the fragment, including when the coach could not answer: the athlete sees
     * their own message plus an explanation, rather than an error page.
     */
    @PostMapping("/chat/messages")
    public String sendMessage(
            @RequestParam String message,
            @RequestParam(required = false) UUID conversationId,
            Model model) {

        CurrentUser user = currentUserProvider.get();
        ChatReply reply = chat.ask(user.id(), conversationId, message);

        UUID thread = reply.isAnswered() ? reply.conversationId() : conversationId;
        model.addAttribute("errorKey", reply.messageKey());
        return renderThread(model, user.id(), thread);
    }

    /** Puts one conversation on the model and returns the fragment that draws it. */
    private String renderThread(Model model, UUID userId, UUID conversationId) {
        model.addAttribute("conversationId", conversationId);
        model.addAttribute("messages",
                conversationId == null ? List.of() : history.messagesOf(conversationId, userId));
        model.addAttribute("conversations",
                history.recentConversations(userId, PageRequest.of(0, 10)));
        return "chat/index";
    }
}
