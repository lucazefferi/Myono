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
 *                  for every athlete not in {@code AI_CONTEXT_ACCOUNTS}, and after fourteen days (04/10)
 * @param eventToEdit la data che il bottone «Correggi la data» apre, o null
 * @param resultFor   il test di cui il bottone «Scrivi il risultato» apre il foglio (06/11), o null
 * @param ofTheDay    il buongiorno, la buonanotte o la risposta al check-up (10/11), o null
 */
public record ChatMessageView(boolean fromCoach, String content, Instant createdAt,
        List<AppSection> links, String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit,
        java.util.UUID resultFor, ChatMessage.OfTheDay ofTheDay) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ChatMessageView {
        links = links == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(links));
    }

    /** Senza il segno della giornata: la forma di prima del 10/11. */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit, java.util.UUID resultFor) {
        this(fromCoach, content, createdAt, links, lookedAt, context, eventToEdit, resultFor, null);
    }

    /** Senza il test di cui scrivere il risultato: la forma di prima del 06/11. */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context, java.util.UUID eventToEdit) {
        this(fromCoach, content, createdAt, links, lookedAt, context, eventToEdit, null, null);
    }

    /** Senza la data da correggere: la forma di prima del 04/11. */
    public ChatMessageView(boolean fromCoach, String content, Instant createdAt, List<AppSection> links,
            String lookedAt, ChatTurnContext context) {
        this(fromCoach, content, createdAt, links, lookedAt, context, null, null, null);
    }
}
