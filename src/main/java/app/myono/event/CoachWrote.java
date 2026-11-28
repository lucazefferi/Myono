package app.myono.event;

import java.util.UUID;

/**
 * Il coach ha scritto un messaggio nella chat dell'atleta (27/11): una risposta, un turno risolto dal server, o un messaggio
 * scritto da solo ({@code CoachNudges}, {@code DayBookends}). Lo pubblica {@code ChatService}, l'unico che salva i messaggi
 * della chat, e lo ascolta {@code CoachPush}, che a salvataggio finito manda la notifica ai telefoni dell'atleta. Porta solo
 * gli identificativi: il testo si rilegge dal database, con l'atleta nella query.
 */
public record CoachWrote(UUID userId, UUID messageId) {
}
