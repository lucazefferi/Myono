package app.koraei.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.koraei.model.AppSection;

/**
 * Resolves the second turn of a write request without asking the model to choose a tool again.
 *
 * <p>The model is useful for understanding the original request and preparing the exact immutable
 * proposal. It is deliberately not the authority for the later one-word answer. When this
 * conversation has one live proposal, an exact confirmation or cancellation is classified and
 * executed here before another provider call can happen. That makes "sì" apply the summary that was
 * shown instead of occasionally making the model propose the same change a second time.
 */
@Service
public class CoachActionTurns {

    private final CoachPendingActions pending;
    private final CoachOperations operations;
    private final AthleteLanguage language;
    private final MessageSource messages;

    public CoachActionTurns(CoachPendingActions pending, CoachOperations operations,
            AthleteLanguage language, MessageSource messages) {
        this.pending = pending;
        this.operations = operations;
        this.language = language;
        this.messages = messages;
    }

    /**
     * Applies or cancels the proposal bound to this athlete and conversation, when the whole message
     * is an explicit decision. A normal question returns empty and continues through the coach.
     */
    public Optional<ResolvedAction> resolve(
            UUID userId, UUID conversationId, String currentMessage) {
        if (conversationId == null) {
            return Optional.empty();
        }

        CoachOperations.PendingDecision decision = operations.pendingDecision(currentMessage);
        if (decision == CoachOperations.PendingDecision.NONE
                || pending.current(userId, conversationId, Instant.now()).isEmpty()) {
            return Optional.empty();
        }

        ToolContext context = new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, userId,
                CoachOperations.CONVERSATION_ID_KEY, conversationId,
                CoachTools.USER_MESSAGE_KEY, currentMessage));
        Map<String, Object> result = decision == CoachOperations.PendingDecision.CONFIRM
                ? operations.confirmPendingChange(context)
                : operations.cancelPendingChange(context);
        return Optional.of(replyFor(userId, result));
    }

    /** The live proposal, used to guarantee that its exact summary is the first-turn reply. */
    public Optional<CoachPendingActions.Pending> current(UUID userId, UUID conversationId) {
        return conversationId == null ? Optional.empty()
                : pending.current(userId, conversationId, Instant.now());
    }

    /** A deterministic, localised first-turn response: exact summary, then one clear question. */
    public String confirmationPrompt(UUID userId, CoachPendingActions.Pending proposal) {
        return message(userId, "chat.action.confirmation", proposal.summary());
    }

    /** Removes a proposal created by a provider turn whose output had to be rejected. */
    public void clear(UUID userId, UUID conversationId) {
        if (conversationId != null) {
            pending.clear(userId, conversationId);
        }
    }

    private ResolvedAction replyFor(UUID userId, Map<String, Object> result) {
        String status = String.valueOf(result.get("status"));
        if ("cancelled".equals(status)) {
            return new ResolvedAction(message(userId, "chat.action.cancelled"), List.of());
        }
        if (!"applied".equals(status)) {
            return new ResolvedAction(message(userId, "chat.action.notApplied"), List.of());
        }

        String action = String.valueOf(result.get("action"));
        return switch (action) {
            case "goals_updated" -> new ResolvedAction(
                    message(userId, "chat.action.goalsApplied"), List.of(AppSection.GOALS));
            case "gym_plans_created" -> new ResolvedAction(
                    message(userId, "chat.action.gymApplied"), List.of(AppSection.GYM_PLANS));
            case "training_week_created" -> new ResolvedAction(
                    message(userId, "chat.action.weekApplied"), List.of(AppSection.SCHEDULED));
            default -> new ResolvedAction(
                    message(userId, "chat.action.applied"), List.of());
        };
    }

    private String message(UUID userId, String key, Object... arguments) {
        return messages.getMessage(key, arguments, language.of(userId).toLocale());
    }

    /** Text stored as the assistant reply and server-owned destinations drawn directly below it. */
    public record ResolvedAction(String markdown, List<AppSection> sections) {

        public ResolvedAction {
            markdown = markdown == null ? "" : markdown;
            sections = sections == null ? List.of() : List.copyOf(sections);
        }
    }
}
