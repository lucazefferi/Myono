package app.myono.dto;

import java.util.UUID;

/**
 * The outcome of asking the coach a question.
 *
 * <p>Failure is a value here, not an exception. The chat is the one feature that depends on an
 * outside provider, and when that provider is slow, down or over budget the athlete should see a
 * sentence explaining it — not an error page that suggests the whole application broke
 * (spec §9.10).
 *
 * @param conversationId the thread this belongs to. Present on success, and also on a failure
 *                       that happened after the thread was created — the athlete's question is
 *                       stored in it, so losing the id would leave them unable to see or continue
 *                       a conversation the application had already started on their behalf. Null
 *                       only when the request was refused before any thread existed
 * @param messageKey     i18n key explaining why there is no answer; null on success
 * @param planLimit      al limite del piano (lotto 5), che cosa si è fermato e il giorno in cui torna: la chat lo
 *                       scrive in un fumetto di Myono con «Vedi i piani», al posto della frase in rosso; null altrimenti
 */
public record ChatReply(UUID conversationId, String messageKey, PlanLimit planLimit) {

    /**
     * An answer, stored in the thread. The reply itself is not carried here: the page draws the
     * thread from the stored messages, and nothing read a second copy.
     */
    public static ChatReply answered(UUID conversationId) {
        return new ChatReply(conversationId, null, null);
    }

    /**
     * No answer, for a reason the athlete can understand and usually act on, and before any thread
     * was created — a blank question, a cap reached, no provider configured.
     */
    public static ChatReply unavailable(String messageKey) {
        return new ChatReply(null, messageKey, null);
    }

    /**
     * No answer, but the thread exists and holds the athlete's question.
     *
     * <p>The distinction is not academic. The provider failing is the common case, and without the
     * id the controller had nothing to render the thread from: the question was written to the
     * database and then became invisible, and the next question opened yet another conversation.
     * Four attempts produced four orphaned single-message conversations before this existed.
     */
    public static ChatReply unavailableInThread(UUID conversationId, String messageKey) {
        return new ChatReply(conversationId, messageKey, null);
    }

    /**
     * Fermata da un tetto del piano (lotto 5): la chiave resta quella del motivo ({@code ai.plan.*}, la frase senza il
     * giorno), e il limite dice il giorno quando si sa.
     */
    public ChatReply atThePlanLimit(PlanLimit limit) {
        return new ChatReply(conversationId, messageKey, limit);
    }

    public boolean isAnswered() {
        return messageKey == null;
    }

    /**
     * Whether what the athlete sent is in the thread now - answered, or stored before the failure.
     *
     * <p>False only for {@link #unavailable}: refused before anything was written, so the words exist
     * nowhere but in the request. The chat page puts them back in the box, and without this it did
     * not: «la casella vuota, il messaggio da nessuna parte» (taglio 7, D1, 26/09).
     */
    public boolean questionKept() {
        return conversationId != null;
    }
}
