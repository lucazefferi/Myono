package app.hybrx.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.model.ChatConversation;
import app.hybrx.model.ChatMessage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;

/**
 * Durable proposal state for operational coach tools.
 *
 * <p>One pending action per conversation is intentional: "sì" can only refer to one exact thing.
 * Proposals are never silently replaced while they are the visible question; the athlete confirms or cancels that one
 * first. <b>Una proposta che il coach ha lasciato indietro invece cede il posto</b> (09/11, {@link #passedOver}): dopo
 * un'altra risposta del coach la chat non le mette più i bottoni, e lasciata viva fermava ogni proposta nuova per 24 ore
 * - «risulta ancora in sospeso una proposta precedente», su una proposta che Luca non vedeva e non poteva chiudere.
 */
@Service
public class CoachPendingActions {

    static final Duration LIFETIME = Duration.ofHours(24);

    private final ChatRepository conversations;
    private final ChatMessageRepository messages;

    public CoachPendingActions(ChatRepository conversations, ChatMessageRepository messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    /**
     * Se il coach ha detto altro dopo la proposta: l'ultima cosa che ha scritto non la contiene (13/10).
     *
     * <p>Ogni domanda che il server scrive su una proposta porta il suo riepilogo intero (il «Confermi?», la lettura di
     * una foto con la domanda sotto, «quanto fa male?», «prima c'è da chiudere la proposta ancora aperta»). Una risposta
     * del modello scritta dopo no, e un sì o un no detto lì risponde a lei: con una proposta aperta il coach aveva
     * chiesto «Vuoi che lasciamo la seduta com'è, senza sostituirla?», Luca aveva risposto «No», e il server aveva
     * annullato la proposta - il contrario di quello che voleva. Senza un messaggio del coach fra gli ultimi letti,
     * niente da dire: falso, e vale com'era.
     */
    @Transactional(readOnly = true)
    public boolean spokenSince(UUID userId, UUID conversationId, Pending proposal) {
        if (proposal == null || proposal.summary() == null || proposal.summary().isBlank()) {
            return false;
        }
        return messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(conversationId, userId,
                        PageRequest.of(0, LOOK_BACK)).stream()
                .filter(said -> said.getRole() == ChatMessage.Role.ASSISTANT)
                .findFirst()
                .map(last -> last.getContent() == null || !last.getContent().contains(proposal.summary()))
                .orElse(false);
    }

    /**
     * Se il coach ha lasciato indietro la proposta: ha scritto dopo di lei, e l'ultima cosa che ha scritto non la contiene
     * (09/11). È {@link #spokenSince} con una condizione in più, il tempo: due proposte nello stesso giro del modello hanno
     * dietro l'ultima risposta del giro prima, che non contiene nemmeno la prima - ma la prima non è stata ancora detta, e la
     * seconda non deve prenderle il posto. Una proposta passata così non ha più i bottoni sotto, e non si può più né
     * confermare né chiudere: la proposta nuova la sostituisce.
     */
    boolean passedOver(UUID userId, UUID conversationId, Pending proposal) {
        if (proposal == null || proposal.summary() == null || proposal.summary().isBlank() || proposal.createdAt() == null) {
            return false;
        }
        return messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(conversationId, userId,
                        PageRequest.of(0, LOOK_BACK)).stream()
                .filter(said -> said.getRole() == ChatMessage.Role.ASSISTANT)
                .findFirst()
                .map(last -> last.getCreatedAt() != null && last.getCreatedAt().isAfter(proposal.createdAt())
                        && (last.getContent() == null || !last.getContent().contains(proposal.summary())))
                .orElse(false);
    }

    /** Quanti messaggi si leggono per trovare l'ultimo del coach: il suo, e la domanda dell'atleta prima. */
    private static final int LOOK_BACK = 4;

    @Transactional(readOnly = true)
    public Optional<Pending> current(UUID userId, UUID conversationId, Instant now) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .filter(conversation -> conversation.hasActivePendingAction(now, LIFETIME))
                .map(Pending::of);
    }

    /**
     * Stores the proposal unless another live one is already visible in this thread. One the coach has passed over
     * ({@link #passedOver}) is not visible any more, and gives way.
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
            Pending live = Pending.of(conversation);
            if (!passedOver(userId, conversationId, live)) {
                return new Proposed(false, live);
            }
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
    public record Pending(String type, String summary, Instant createdAt, String payload) {

        /** Senza il contenuto: quello che conta per i bottoni è il tipo. */
        public Pending(String type, String summary, Instant createdAt) {
            this(type, summary, createdAt, null);
        }

        static Pending of(ChatConversation conversation) {
            return new Pending(conversation.getPendingActionType(), conversation.getPendingActionSummary(),
                    conversation.getPendingActionCreatedAt(), conversation.getPendingActionPayload());
        }

        /** Una proposta che sposta sedute della settimana: sotto, le due file con le frecce e «Applica» / «Lascia com'è». */
        public boolean movesSessions() {
            return CoachOperations.WEEK_REARRANGE.equals(type);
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
         *
         * <p>E la domanda del numero di un dolore (16/10): un dolore detto dentro a una domanda - «correndo di mesopiede mi
         * si strina il polpaccio, di tallone sovraccarico il ginocchio» - perdeva la risposta, e dopo il numero arrivava
         * solo «Segnato». Luca, con accanto la risposta di un altro assistente: <i>«La vedi la differenza?»</i>. La scala
         * non conferma niente che la risposta possa confondere: è un numero da toccare.
         */
        public boolean keepsTheReading() {
            return CoachOperations.WORKOUT_PHOTO.equals(type) || CoachOperations.PAIN_RATE.equals(type)
                    || offersAWorkoutChoice();
        }
    }

    public record Proposed(boolean stored, Pending pending) {
    }
}
