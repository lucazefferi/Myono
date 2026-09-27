package app.hybrx.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.hybrx.model.AppSection;

/**
 * Resolves the second turn of a write request without asking the model to choose a tool again.
 *
 * <p>The model is useful for understanding the original request and preparing the exact immutable
 * proposal. It is deliberately not the authority for the later one-word answer. When this
 * conversation has one live proposal, an exact confirmation or cancellation is classified and
 * executed here before another provider call can happen. That makes "sì" apply the summary that was
 * shown instead of occasionally making the model propose the same change a second time.
 *
 * <p>Two ways in: a typed word ({@link #resolve}, only while a proposal is alive, otherwise the word is
 * an ordinary question) and the two buttons under the proposal ({@link #decide}, which never become a
 * question: with no live proposal the caller answers a fixed sentence, 26/09).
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

    /**
     * Applies or cancels the live proposal for one of the two buttons under it, or returns empty when
     * there is none to decide: the caller answers that with a fixed sentence and no provider call.
     *
     * <p>The word travels as the athlete's message, in their language from the bundle - the same one
     * the button shows - because {@link CoachOperations#confirmPendingChange} checks it again under the
     * conversation's lock: a context without the word answers {@code explicit_confirmation_required},
     * and nothing would ever be applied (taglio 7, critica del server E1).
     *
     * <p>A proposal found alive here and closed under the lock is empty too, like one never found. The
     * check above reads without the lock: two taps on «Sì» without the script, 150 ms apart, both see
     * it alive, the first applies it, and the second found it gone and wrote «Non ho potuto applicare
     * la proposta. Chiedimi di prepararla di nuovo.» into the thread for good - under a proposal that
     * had just been applied, inviting a second paid request for it (verifica del server, D1, 27/09).
     */
    public Optional<ResolvedAction> decide(UUID userId, UUID conversationId, boolean yes) {
        if (conversationId == null || pending.current(userId, conversationId, Instant.now()).isEmpty()) {
            return Optional.empty();
        }
        ToolContext context = new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, userId,
                CoachOperations.CONVERSATION_ID_KEY, conversationId,
                CoachTools.USER_MESSAGE_KEY, wordFor(userId, yes)));
        Map<String, Object> result = yes
                ? operations.confirmPendingChange(context)
                : operations.cancelPendingChange(context);
        if (closedMeanwhile(result)) {
            return Optional.empty();
        }
        return Optional.of(replyFor(userId, result));
    }

    /** The proposal was closed between the unlocked check and the lock: another request decided it. */
    private static boolean closedMeanwhile(Map<String, Object> result) {
        return "no_live_proposal".equals(result.get("reason"))
                || "nothing_to_cancel".equals(result.get("status"));
    }

    /** «Sì» or «No» in the athlete's language: what the button says, and the turn written for it. */
    public String wordFor(UUID userId, boolean yes) {
        return message(userId, yes ? "chat.action.confirmYes" : "chat.action.confirmNo");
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
