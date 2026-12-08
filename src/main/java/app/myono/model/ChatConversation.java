package app.myono.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One thread of conversation with the coach (RF-10).
 *
 * <p>Conversations are kept so an athlete can return to a discussion, and so the last few
 * exchanges can be replayed to the model as context. The title is simply the first question,
 * truncated — generating one with the model would cost a second call for something nobody reads
 * twice.
 */
@Entity
@Table(name = "chat_conversations")
public class ChatConversation {

    /** Longest title stored; the column is VARCHAR(120). */
    private static final int MAX_TITLE = 120;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "title", nullable = false, length = MAX_TITLE)
    private String title;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /**
     * One exact operation waiting for the athlete's confirmation.
     *
     * <p>The payload is produced and validated by the server; the model never sends it back when
     * executing. Keeping it on the conversation binds a bare "sì" to the proposal that was shown in
     * this thread, rather than letting it approve an unrelated or reconstructed request.
     */
    @Column(name = "pending_action_type", length = 40)
    private String pendingActionType;

    @Column(name = "pending_action_payload", columnDefinition = "text")
    private String pendingActionPayload;

    @Column(name = "pending_action_summary", columnDefinition = "text")
    private String pendingActionSummary;

    @Column(name = "pending_action_created_at")
    private Instant pendingActionCreatedAt;

    /**
     * La proposta in attesa l'ha chiesta l'atleta, con parole sue trovate nel messaggio del turno (V277, 08/12): alla fine del
     * turno il server la applica da sé, con «Annulla» sotto, invece di chiedere «Confermo». Falso per tutto quello che propone
     * l'app, e per un pacchetto di più passi. Scritto dal server.
     */
    @Column(name = "pending_action_asked", nullable = false)
    private boolean pendingActionAsked;

    /**
     * L'inverso dell'ultima settimana riorganizzata qui, per rimetterla com'era.
     *
     * <p>Non e' una proposta in attesa, ed e' il motivo per cui ha colonne sue: se lo fosse, il
     * prossimo "si'" dell'atleta - a qualunque domanda - disfarebbe la settimana appena sistemata.
     * Diventa una proposta solo quando l'atleta chiede di tornare indietro. Scritto dal server.
     */
    @Column(name = "rearrangement_undo", columnDefinition = "text")
    private String rearrangementUndo;

    @Column(name = "rearrangement_undo_at")
    private Instant rearrangementUndoAt;

    protected ChatConversation() {
    }

    /** Ricorda come tornare indietro dall'ultima riorganizzazione; null la dimentica. */
    public void rememberUndo(String payload, Instant at) {
        this.rearrangementUndo = payload;
        this.rearrangementUndoAt = payload == null ? null : at;
    }

    public String getRearrangementUndo() {
        return rearrangementUndo;
    }

    public Instant getRearrangementUndoAt() {
        return rearrangementUndoAt;
    }

    public ChatConversation(UUID id, UUID userId, String firstQuestion) {
        this.id = id;
        this.userId = userId;
        this.title = toTitle(firstQuestion);
    }

    /** Trims the opening question into something that fits a list entry. */
    private static String toTitle(String question) {
        String cleaned = question == null || question.isBlank() ? "New conversation" : question.strip();
        return cleaned.length() <= MAX_TITLE ? cleaned : cleaned.substring(0, MAX_TITLE - 1) + "…";
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void proposeAction(String type, String payload, String summary, Instant now) {
        if (type == null || type.isBlank() || payload == null || payload.isBlank()
                || summary == null || summary.isBlank() || now == null) {
            throw new IllegalArgumentException("A pending coach action must be complete");
        }
        pendingActionType = type;
        pendingActionPayload = payload;
        pendingActionSummary = summary;
        pendingActionCreatedAt = now;
        pendingActionAsked = false;
    }

    /** La proposta appena scritta l'ha chiesta l'atleta (V277): vedi {@link #isPendingActionAsked}. */
    public void markPendingActionAsked() {
        pendingActionAsked = pendingActionType != null;
    }

    /** Se la proposta in attesa l'ha chiesta l'atleta con parole sue (V277), e si fa senza chiedere «Confermo». */
    public boolean isPendingActionAsked() {
        return pendingActionAsked;
    }

    /** Whether the complete proposal is still confirmable at {@code now}. */
    public boolean hasActivePendingAction(Instant now, Duration lifetime) {
        return pendingActionType != null && pendingActionPayload != null
                && pendingActionSummary != null && pendingActionCreatedAt != null
                && !pendingActionCreatedAt.plus(lifetime).isBefore(now);
    }

    public void clearPendingAction() {
        pendingActionType = null;
        pendingActionPayload = null;
        pendingActionSummary = null;
        pendingActionCreatedAt = null;
        pendingActionAsked = false;
    }

    public String getPendingActionType() {
        return pendingActionType;
    }

    public String getPendingActionPayload() {
        return pendingActionPayload;
    }

    public String getPendingActionSummary() {
        return pendingActionSummary;
    }

    public Instant getPendingActionCreatedAt() {
        return pendingActionCreatedAt;
    }
}
