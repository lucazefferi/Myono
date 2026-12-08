package app.myono.dto;

import java.time.Instant;
import java.util.List;

import app.myono.model.AppSection;
import app.myono.model.ChatMessage;

/**
 * One message as the page shows it.
 *
 * @param fromCoach true for the coach's reply, false for the athlete's question
 * @param content   for a coach reply this is sanitised HTML rendered with {@code th:utext}; for an
 *                  athlete's question it is plain text, escaped by the template with {@code th:text}
 * @param links     the sections the coach offered under this reply, empty on every other message.
 *                  Constants and not addresses: the path comes from {@link AppSection}, so nothing
 *                  the model wrote can end up as a destination on the page
 * @param lookedAt  what the coach looked at for this reply, written by the server and shown under it;
 *                  null on every message the model did not write
 * @param context   what the model was given for this reply, shown in a fold above it; null on a question,
 *                  for every athlete not in {@code ADMIN_ACCOUNTS}, and after fourteen days (04/10)
 * @param eventToEdit la data che il bottone «Correggi la data» apre, o null
 * @param resultFor   il test di cui il bottone «Scrivi il risultato» apre il foglio (06/11), o null
 * @param ofTheDay    il buongiorno, la buonanotte o la risposta al check-up (10/11), o null
 * @param note        la nota della diagnosi sotto la risposta (01/12), testo scritto dal server, o null
 * @param id          il messaggio, per il suo «Annulla» (08/12)
 * @param doneCard    la carta di quello che il «Fatto» ha cambiato (08/12), o null
 * @param undoable    se sotto c'è «Annulla»: c'è il suo inverso, e non è stato annullato
 * @param undoneAt    quando è stato annullato, o null
 */
public record ChatMessageView(boolean fromCoach, String content, Instant createdAt,
        List<AppSection> links, String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit,
        java.util.UUID resultFor, ChatMessage.OfTheDay ofTheDay, String note, java.util.UUID id, ProposalCard doneCard,
        boolean undoable, Instant undoneAt) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ChatMessageView {
        links = links == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(links));
    }

    /** Senza quello che ha fatto (08/12): la forma di prima di «Annulla». */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit, java.util.UUID resultFor,
            ChatMessage.OfTheDay ofTheDay, String note) {
        this(fromCoach, content, createdAt, links, lookedAt, context, eventToEdit, resultFor, ofTheDay, note, null, null,
                false, null);
    }

    /** Senza la nota della diagnosi: la forma di prima del 01/12. */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit, java.util.UUID resultFor,
            ChatMessage.OfTheDay ofTheDay) {
        this(fromCoach, content, createdAt, links, lookedAt, context, eventToEdit, resultFor, ofTheDay, null);
    }

    /** Senza il segno della giornata: la forma di prima del 10/11. */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit, java.util.UUID resultFor) {
        this(fromCoach, content, createdAt, links, lookedAt, context, eventToEdit, resultFor, null, null);
    }

    /** Senza il test di cui scrivere il risultato: la forma di prima del 06/11. */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit) {
        this(fromCoach, content, createdAt, links, lookedAt, context, eventToEdit, null, null, null);
    }

    /** Senza la data da correggere: la forma di prima del 04/11. */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context) {
        this(fromCoach, content, createdAt, links, lookedAt, context, null, null, null, null);
    }
}
