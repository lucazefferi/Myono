package app.hybrx.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.model.ChatConversation;
import app.hybrx.repository.ChatRepository;

/**
 * Durable proposal state for operational coach tools.
 *
 * <p>One pending action per conversation is intentional: "sì" can only refer to one exact thing.
 * Proposals are never silently replaced; the athlete confirms or cancels the visible one first.
 */
@Service
public class CoachPendingActions {

    static final Duration LIFETIME = Duration.ofHours(24);

    private final ChatRepository conversations;

    public CoachPendingActions(ChatRepository conversations) {
        this.conversations = conversations;
    }

    @Transactional(readOnly = true)
    public Optional<Pending> current(UUID userId, UUID conversationId, Instant now) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .filter(conversation -> conversation.hasActivePendingAction(now, LIFETIME))
                .map(Pending::of);
    }

    /**
     * Stores the proposal unless another live one is already visible in this thread.
     *
     * <p>The row lock closes the race between two tool calls in the same model turn.
     */
    @Transactional
    public Proposed propose(UUID userId, UUID conversationId, String type, String payload,
            String summary, Instant now) {
        ChatConversation conversation = conversations.lockByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Coach action executed outside its athlete conversation"));
        if (conversation.hasActivePendingAction(now, LIFETIME)) {
            return new Proposed(false, Pending.of(conversation));
        }
        conversation.clearPendingAction();
        conversation.proposeAction(type, payload, summary, now);
        return new Proposed(true, Pending.of(conversation));
    }

    /**
     * Clears a proposal that must not remain confirmable, such as one produced during a provider
     * turn whose final answer was rejected before the athlete could see its summary.
     */
    @Transactional
    public void clear(UUID userId, UUID conversationId) {
        conversations.lockByIdAndUserId(conversationId, userId)
                .ifPresent(ChatConversation::clearPendingAction);
    }

    /**
     * La proposta viva, con il suo tipo: da lui la chat sa quali bottoni mettere sotto (05/10, il dolore).
     */
    public record Pending(String type, String summary, Instant createdAt) {

        static Pending of(ChatConversation conversation) {
            return new Pending(conversation.getPendingActionType(), conversation.getPendingActionSummary(),
                    conversation.getPendingActionCreatedAt());
        }

        public Instant expiresAt() {
            return createdAt.plus(LIFETIME);
        }

        /** «Quanto fa male, da 0 a 10?»: sotto, le undici pillole e non Sì e No. */
        public boolean asksARating() {
            return CoachOperations.PAIN_RATE.equals(type);
        }

        /** Un dolore forte: «Toglile», «Riducile», «No». */
        public boolean offersTwoWays() {
            return CoachOperations.PAIN_CHOICE.equals(type);
        }

        /** Un allenamento da una foto con un dubbio: «Aggiungili a quello», «È un altro allenamento», «No» (10/10). */
        public boolean offersAWorkoutChoice() {
            return CoachOperations.WORKOUT_PHOTO_CHOICE.equals(type);
        }

        /**
         * Una proposta che arriva sotto la lettura del coach, e non al suo posto: un allenamento da una foto (10/10). La
         * lettura dello screen è quello che l'atleta ha chiesto, e la domanda in fondo dice lo stesso che cosa conferma.
         */
        public boolean keepsTheReading() {
            return CoachOperations.WORKOUT_PHOTO.equals(type) || offersAWorkoutChoice();
        }
    }

    public record Proposed(boolean stored, Pending pending) {
    }
}
